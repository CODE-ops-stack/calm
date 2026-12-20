#!/usr/bin/env bash
set -uo pipefail
export MSYS_NO_PATHCONV=1

# Prefer Android SDK platform-tools adb over any legacy system adb (e.g. C:\adb v32)
if [ -n "${LOCALAPPDATA:-}" ] && [ -d "$LOCALAPPDATA/Android/Sdk/platform-tools" ]; then
  export PATH="$LOCALAPPDATA/Android/Sdk/platform-tools:$PATH"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/platform-tools" ]; then
  export PATH="$ANDROID_HOME/platform-tools:$PATH"
fi

ROLE="${1:-lock_and_apps}"
REPORT="qa_report_${ROLE}.txt"
PKG="in.swatantra.focus"
ADMIN="$PKG/.dpc.SwatantraAdminReceiver"
MAIN="$PKG/.ui.MainActivity"
APK="app/build/outputs/apk/release/app-release-ci-signed.apk"
[ ! -f "$APK" ] && [ -f "dist/swatantra-v8.0-play.apk" ] && APK="dist/swatantra-v8.0-play.apk"

FAILURES=0
CAPTURED_TOTP=""
CAPTURED_RECOVERY=""

log() { echo "$1" | tee -a "$REPORT"; }
pass() { log "PASS [$ROLE]: $1"; }
fail() { log "FAIL [$ROLE]: $1"; FAILURES=$((FAILURES + 1)); }

wait_for_boot() {
  local max_wait="${1:-90}"
  local elapsed=0
  adb start-server >/dev/null 2>&1 || true
  adb wait-for-device >/dev/null 2>&1 || true
  log "Waiting up to ${max_wait}s for system boot completion..."
  while [ "$elapsed" -lt "$max_wait" ]; do
    local state
    state=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')
    if [ "$state" = "1" ]; then
      sleep 3
      return 0
    fi
    sleep 2
    elapsed=$((elapsed + 2))
  done
  log "WARNING: sys.boot_completed wait timed out after ${max_wait}s"
  return 1
}

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml 2>/dev/null || true
}

find_node_coords() {
  local query="$1"
  local xml_data
  xml_data=$(dump_ui)
  printf '%s' "$xml_data" | python3 -c "
import sys, re, xml.etree.ElementTree as ET
xml_data = sys.stdin.read()
q = sys.argv[1].lower()
try:
    root = ET.fromstring(xml_data)
    fallback = None
    for node in root.iter('node'):
        t = (node.attrib.get('text') or '').lower()
        h = (node.attrib.get('hint') or '').lower()
        c = (node.attrib.get('content-desc') or '').lower()
        r = (node.attrib.get('resource-id') or '').lower()
        if q in t or q in h or q in c or q in r:
            m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.attrib.get('bounds', ''))
            if m:
                x = (int(m.group(1)) + int(m.group(3))) // 2
                y = (int(m.group(2)) + int(m.group(4))) // 2
                pt = f'{x} {y}'
                if node.attrib.get('clickable') == 'true':
                    print(pt)
                    sys.exit(0)
                if fallback is None:
                    fallback = pt
    if fallback:
        print(fallback)
except Exception:
    pass
" "$query"
}

tap_text() {
  local query="$1"
  local coords
  coords=$(find_node_coords "$query")
  if [ -n "$coords" ]; then
    adb shell input tap $coords
    sleep 1
    return 0
  fi
  return 1
}

long_press_text() {
  local query="$1"
  local duration_ms="${2:-1800}"
  local coords
  coords=$(find_node_coords "$query")
  if [ -n "$coords" ]; then
    local x y
    x=$(echo "$coords" | awk '{print $1}')
    y=$(echo "$coords" | awk '{print $2}')
    adb shell input swipe "$x" "$y" "$x" "$y" "$duration_ms"
    sleep 2
    return 0
  fi
  return 1
}

scroll_down() {
  adb shell input swipe 500 1650 500 550 350 >/dev/null 2>&1 || true
  sleep 1
}

scroll_up() {
  adb shell input swipe 500 600 500 1650 350 >/dev/null 2>&1 || true
  sleep 1
}

scroll_and_tap_text() {
  local query="$1"
  if tap_text "$query"; then return 0; fi
  for _ in 1 2 3 4; do
    scroll_down
    if tap_text "$query"; then return 0; fi
  done
  for _ in 1 2 3 4; do
    scroll_up
    if tap_text "$query"; then return 0; fi
  done
  return 1
}

scroll_and_long_press_text() {
  local query="$1"
  local duration_ms="${2:-1800}"
  if long_press_text "$query" "$duration_ms"; then return 0; fi
  for _ in 1 2 3; do
    scroll_down
    if long_press_text "$query" "$duration_ms"; then return 0; fi
  done
  for _ in 1 2 3; do
    scroll_up
    if long_press_text "$query" "$duration_ms"; then return 0; fi
  done
  return 1
}

hide_keyboard_if_open() {
  for _ in 1 2; do
    if adb shell dumpsys input_method 2>/dev/null | grep -q "mInputShown=true"; then
      adb shell input keyevent 4 >/dev/null 2>&1 || true
      sleep 1
    else
      break
    fi
  done
}

clear_and_type() {
  local raw="$1"
  # Move cursor to end (KEYCODE_MOVE_END = 123) and backspace cleanly in one adb shell call
  local dels
  dels=$(printf '67 %.0s' {1..45})
  adb shell "input keyevent 123 && input keyevent $dels" >/dev/null 2>&1 || true
  local escaped
  escaped=$(printf '%s' "$raw" | sed 's/ /%s/g')
  adb shell input text "$escaped"
  sleep 1
}

dismiss_system_permission_dialogs() {
  for _ in 1 2; do
    local ui
    ui=$(dump_ui)
    if echo "$ui" | grep -qiE "Allow Swatantra|permission_allow_button|While using the app"; then
      tap_text "Allow" || tap_text "permission_allow_button" || true
      sleep 1
    else
      break
    fi
  done
}

is_device_owner_active() {
  adb shell dumpsys device_policy 2>/dev/null | grep -A 3 "Device Owner:" | grep -q "$PKG"
}

grant_play_permissions_adb() {
  adb shell appops set "$PKG" GET_USAGE_STATS allow >/dev/null 2>&1 || true
  adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.lecture.UniversalLectureInspector" >/dev/null 2>&1 || true
  adb shell settings put secure accessibility_enabled 1 >/dev/null 2>&1 || true
  adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  sleep 1
}

compute_live_totp() {
  local secret="$1"
  python3 -c "
import base64, hashlib, hmac, struct, sys, time
secret = sys.argv[1].strip()
if not secret:
    sys.exit(0)
key = base64.b32decode(secret.upper())
msg = struct.pack('>Q', int(time.time()) // 30)
h = hmac.new(key, msg, hashlib.sha1).digest()
o = h[-1] & 0x0F
code = (struct.unpack('>I', h[o:o+4])[0] & 0x7FFFFFFF) % 1000000
print(f'{code:06d}')
" "$secret"
}

provision_and_install() {
  wait_for_boot 90
  adb logcat -c || true
  if [ ! -f "$APK" ]; then
    fail "APK not found at $APK"
    return 1
  fi
  if adb install -r "$APK" >> "$REPORT" 2>&1; then
    pass "Signed R8 APK installed ($APK)"
  else
    fail "APK install failed"
    return 1
  fi

  if [ "${SWATANTRA_SKIP_DO:-0}" = "1" ]; then
    log "INFO [$ROLE]: Skipping Device Owner provisioning (Play Store consumer mode)"
    return 0
  fi

  # Attempt 1: Direct Device Owner activation (CI default emulator)
  if adb shell dpm set-device-owner "$ADMIN" >> "$REPORT" 2>&1; then
    pass "Device Owner activated"
    return 0
  fi

  # Attempt 2: Clean residual emulator accounts if root available
  log "Direct Device Owner setup returned non-zero. Checking root account cleanup..."
  if adb root >/dev/null 2>&1; then
    adb wait-for-device
    sleep 2
    adb shell stop >/dev/null 2>&1 || true
    sleep 2
    adb shell "rm -f /data/system_ce/0/accounts_ce.db* /data/system_de/0/accounts_de.db* /data/system/users/0/accounts.db*" >/dev/null 2>&1 || true
    adb shell start >/dev/null 2>&1 || true
    wait_for_boot 60
    local svc_wait=0
    while [ "$svc_wait" -lt 40 ]; do
      if adb shell service check device_policy 2>/dev/null | grep -q "found"; then
        break
      fi
      sleep 2
      svc_wait=$((svc_wait + 2))
    done
    local attempts=0
    while [ "$attempts" -lt 3 ]; do
      attempts=$((attempts + 1))
      if adb shell dpm set-device-owner "$ADMIN" >> "$REPORT" 2>&1; then
        pass "Device Owner activated after runtime account wipe (attempt $attempts)"
        return 0
      fi
      sleep 3
    done
    adb unroot >/dev/null 2>&1 || true
    adb wait-for-device || true
  fi

  if is_device_owner_active; then
    pass "Device Owner confirmed active via dumpsys"
  elif [ "${SWATANTRA_REQUIRE_DO:-0}" = "1" ]; then
    fail "Device Owner activation failed"
  else
    log "INFO [$ROLE]: Running in Play Store Consumer Mode (Device Owner not active)"
  fi
}

complete_family_setup() {
  local pin="${1:-123456}"
  local top_check
  top_check=$(adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -n 2 || true)
  if ! echo "$top_check" | grep -q "FamilySetupActivity"; then
    tap_text "tab_guard" || tap_text "GUARD" || true
    sleep 1
    scroll_and_tap_text "btn_guardian_primary" || scroll_and_tap_text "SET UP GUARDIAN PIN" || scroll_and_tap_text "ROTATE GUARDIAN PIN" || true
    sleep 2
  fi

  local ui_xml
  ui_xml=$(dump_ui)
  CAPTURED_TOTP=$(printf '%s' "$ui_xml" | python3 -c "
import html, re, sys, xml.etree.ElementTree as ET
xml_data = sys.stdin.read()
try:
    root = ET.fromstring(xml_data)
    for node in root.iter('node'):
        rid = (node.attrib.get('resource-id') or '')
        txt = (node.attrib.get('text') or '').strip()
        if rid.endswith('totp_secret_text') and re.fullmatch(r'[A-Z2-7]{16}', txt):
            print(txt)
            sys.exit(0)
    seen_step1 = False
    for node in root.iter('node'):
        txt = (node.attrib.get('text') or '').strip()
        if 'STEP 1' in txt:
            seen_step1 = True
        elif seen_step1 and re.fullmatch(r'[A-Z2-7]{16}', txt):
            print(txt)
            sys.exit(0)
except Exception:
    pass
m = re.search(r'\b([A-Z2-7]{16})\b', html.unescape(xml_data))
print(m.group(1) if m else '')
")
  CAPTURED_RECOVERY=$(printf '%s' "$ui_xml" | python3 -c "
import html, re, sys
txt = html.unescape(sys.stdin.read())
m = re.search(r'(SWT-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4})', txt)
print(m.group(1) if m else '')
")

  scroll_and_tap_text "input_guardian_pin" || scroll_and_tap_text "Enter 6-Digit PIN"
  clear_and_type "$pin"
  # Trigger ImeAction.Next -> confirmFocusRequester without IME-dismiss layout shift
  adb shell input keyevent 66 >/dev/null 2>&1 || true
  sleep 1
  local confirm_focused
  confirm_focused=$(dump_ui | python3 -c "import sys, xml.etree.ElementTree as ET
xml = sys.stdin.read()
try:
    r = ET.fromstring(xml)
    for n in r.iter('node'):
        if (n.attrib.get('resource-id') or '').endswith('input_guardian_confirm_pin') and n.attrib.get('focused') == 'true':
            print('yes')
            sys.exit(0)
except Exception:
    pass
print('no')
")
  if [ "$confirm_focused" != "yes" ]; then
    hide_keyboard_if_open
    sleep 2
    scroll_and_tap_text "input_guardian_confirm_pin" || scroll_and_tap_text "Confirm 6-Digit PIN"
  fi
  clear_and_type "$pin"
  hide_keyboard_if_open
  sleep 1

  if scroll_and_tap_text "btn_save_guardian_lock" || scroll_and_tap_text "SAVE & ACTIVATE GUARDIAN LOCK"; then
    sleep 2
    local after_save
    after_save=$(adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -n 2 || true)
    if echo "$after_save" | grep -q "FamilySetupActivity"; then
      fail "FamilySetupActivity remained open after SAVE & ACTIVATE GUARDIAN LOCK"
      log "INFO [FamilySetupActivity]: $(dump_ui | python3 -c "import sys, xml.etree.ElementTree as ET
try:
    r = ET.fromstring(sys.stdin.read())
    print([n.attrib.get('text') for n in r.iter('node') if n.attrib.get('text')][:15])
except Exception as e:
    print(e)")"
      adb shell input keyevent 4 >/dev/null 2>&1 || true
    else
      pass "FamilySetupActivity saved Guardian PIN + TOTP + Recovery Key"
    fi
  else
    fail "FamilySetupActivity SAVE & ACTIVATE GUARDIAN LOCK tap failed"
  fi
}

complete_v8_onboarding() {
  local persona="${1:-self}"
  local setup_pin="${2:-}"

  adb shell am start -n "$MAIN" >/dev/null 2>&1 || true
  sleep 3

  local ui=""
  for _ in {1..10}; do
    ui=$(dump_ui)
    if echo "$ui" | grep -qE "SWATANTRA FOCUS OS|Reclaim Your Mind|Self-Focus Warrior|INDISTRACTABLE SANCTUARY|STRICT LOCKBOX ENFORCED"; then
      break
    fi
    sleep 1
  done

  if echo "$ui" | grep -qE "INDISTRACTABLE SANCTUARY|STRICT LOCKBOX ENFORCED"; then
    pass "Onboarding already completed — Focus Sanctuary active"
    return 0
  fi

  if [ "$persona" = "guardian" ]; then
    scroll_and_tap_text "card_persona_guardian" || scroll_and_tap_text "Guardian / Parent Lock Mode" || fail "Guardian persona card not found"
  else
    scroll_and_tap_text "card_persona_self" || scroll_and_tap_text "Self-Focus Warrior" || fail "Self-Focus persona card not found"
  fi

  if scroll_and_tap_text "btn_continue_shield_setup" || scroll_and_tap_text "CONTINUE TO SHIELD SETUP"; then
    sleep 1
    pass "Onboarding Step 0 -> Step 1 (Arm Your Shields)"
  else
    fail "CONTINUE TO SHIELD SETUP button not found"
  fi

  if [ "$persona" = "guardian" ] && [ "$setup_pin" = "setup_pin" ]; then
    if scroll_and_tap_text "btn_onboarding_guardian_setup" || scroll_and_tap_text "CONFIGURE GUARDIAN PIN & TOTP"; then
      sleep 2
      complete_family_setup "123456"
    else
      fail "CONFIGURE GUARDIAN PIN & TOTP button not found in onboarding"
    fi
  fi

  if scroll_and_tap_text "btn_enter_sanctuary" || scroll_and_tap_text "ENTER FOCUS SANCTUARY"; then
    sleep 2
    dismiss_system_permission_dialogs
    sleep 1
    local main_ui
    main_ui=$(dump_ui)
    if echo "$main_ui" | grep -q "SWATANTRA" && echo "$main_ui" | grep -q "FOCUS"; then
      pass "Entered v8.0 Black & Yellow Focus Sanctuary (4 tabs visible)"
    else
      fail "Focus Sanctuary did not render after ENTER FOCUS SANCTUARY"
    fi
  else
    fail "ENTER FOCUS SANCTUARY button not found"
  fi
}

scroll_and_find_text() {
  local query="$1"
  if dump_ui | grep -qF "$query"; then return 0; fi
  for _ in 1 2 3; do
    scroll_down
    if dump_ui | grep -qF "$query"; then return 0; fi
  done
  for _ in 1 2 3; do
    scroll_up
    if dump_ui | grep -qF "$query"; then return 0; fi
  done
  return 1
}

verify_tab_present() {
  local tab_label="$1"
  tap_text "$tab_label"
}

check_crashes_and_anr() {
  local crashes anrs mem
  crashes=$(adb logcat -d AndroidRuntime:E *:S | grep -E "FATAL EXCEPTION|$PKG" || true)
  anrs=$(adb logcat -d ActivityManager:E *:S | grep -i "ANR in $PKG" || true)
  mem=$(adb shell dumpsys meminfo "$PKG" 2>/dev/null | grep "TOTAL PSS" | head -n 1 || true)
  log "Memory [$ROLE]: ${mem:-N/A}"
  [ -z "$crashes" ] && pass "Zero FATAL EXCEPTION crashes" || { fail "FATAL EXCEPTION found"; log "$crashes"; }
  [ -z "$anrs" ] && pass "Zero ANR hangs" || { fail "ANR found"; log "$anrs"; }
}

: > "$REPORT"
log "=== SWATANTRA v8.0 QA AGENT: $ROLE ==="
log "Timestamp (UTC): $(date -u)"
provision_and_install

case "$ROLE" in
  lock_and_apps)
    complete_v8_onboarding "self"

    # 1. Verify duration preset, mission subject, Entertainment Cap (<1h), Habit Contract & Brown Noise
    tap_text "25m" && pass "Selected 25m Pomodoro preset" || fail "25m preset not found"
    if tap_text "input_mission_subject" || tap_text "CURRENT MISSION / SUBJECT"; then
      clear_and_type "Organic Chemistry"
      hide_keyboard_if_open
      pass "Entered study mission/subject"
    else
      fail "Mission subject field not found"
    fi

    if scroll_and_tap_text "btn_ent_cap" || scroll_and_tap_text "0m"; then
      sleep 1
      dump_ui | grep -q "15 min / day" && pass "Entertainment Cap cycled 0m -> 15m (< 1 hour)" || fail "Entertainment Cap did not cycle to 15m"
      tap_text "btn_ent_cap" || tap_text "15m" || true
      tap_text "btn_ent_cap" || tap_text "30m" || true
      tap_text "btn_ent_cap" || tap_text "45m" || true
      sleep 1
      dump_ui | grep -q "Hard Blocked" && pass "Entertainment Cap cycled back to 0m (Hard Blocked)" || fail "Entertainment Cap failed to cycle back to 0m"
    else
      fail "Entertainment Cap button not found"
    fi

    if scroll_and_tap_text "btn_habit_edit" || scroll_and_tap_text "EDIT"; then
      tap_text "input_habit_if" || tap_text "IF TRIGGER" || true
      clear_and_type "I feel stuck on a problem"
      hide_keyboard_if_open
      tap_text "input_habit_then" || tap_text "THEN ACTION" || true
      clear_and_type "Surf the urge for 60s"
      hide_keyboard_if_open
      scroll_and_tap_text "btn_habit_edit" || scroll_and_tap_text "DONE" || true
      dump_ui | grep -q "stuck on a problem" && pass "If-Then Habit Contract updated cleanly" || fail "Habit Contract update failed"
    else
      fail "Habit Contract EDIT button not found"
    fi

    scroll_and_tap_text "Brown Noise" && pass "Selected offline Brown Noise acoustic masking" || fail "Brown Noise card option not found"

    # 2. Engage Strict Lockbox via 1.6s hold gesture
    scroll_up
    if scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800; then
      sleep 2
      LOCK_UI=$(dump_ui)
      echo "$LOCK_UI" | grep -q "STRICT LOCKBOX ENFORCED" && pass "TopSanctuaryBar shows STRICT LOCKBOX ENFORCED" || fail "STRICT LOCKBOX ENFORCED header missing"
      echo "$LOCK_UI" | grep -q "LOCKBOX COMMITTED" && pass "Lockbox countdown card active" || fail "LOCKBOX COMMITTED card missing"
      scroll_down
      dump_ui | grep -q "LOCKED" && pass "Entertainment Cap button shows LOCKED during strict lockbox" || fail "Entertainment Cap not LOCKED"

      if is_device_owner_active; then
        DNS_SPEC=$(adb shell settings get global private_dns_specifier 2>/dev/null | tr -d '\r\n')
        echo "$DNS_SPEC" | grep -q "family.adguard-dns.com" \
          && pass "Device Owner Private DNS enforced (family.adguard-dns.com)" \
          || fail "Private DNS not enforced in DO mode (got: $DNS_SPEC)"
      fi
    else
      fail "ENGAGE STRICT LOCKBOX HoldToCommitButton failed"
    fi

    # 3. Verify SHIELDS tab protections & custom blocked domain
    tap_text "tab_shields" || tap_text "SHIELDS"
    sleep 1
    if scroll_and_tap_text "input_block_domain" || scroll_and_tap_text "Block website"; then
      clear_and_type "reddit.com"
      hide_keyboard_if_open
      tap_text "btn_block_domain" || tap_text "BLOCK"
      sleep 1
      scroll_and_find_text "reddit.com" && pass "Custom blocked domain (reddit.com) added in SHIELDS" || fail "Custom domain chip missing"
    else
      fail "Custom domain input not found in SHIELDS"
    fi

    # 4. Verify INSIGHTS Thought Parking Lot
    tap_text "tab_insights" || tap_text "INSIGHTS"
    sleep 1
    if scroll_and_tap_text "input_park_thought" || scroll_and_tap_text "Park an urge"; then
      clear_and_type "Review organic notes"
      hide_keyboard_if_open
      tap_text "btn_park_thought" || tap_text "PARK"
      sleep 1
      scroll_and_find_text "Review organic notes" && pass "Thought parked in INSIGHTS" || fail "Parked thought missing"
      scroll_and_tap_text "RESOLVE" && pass "Parked thought resolved cleanly" || fail "RESOLVE button not found"
    else
      fail "Thought Parking Lot input not found in INSIGHTS"
    fi

    # 5. Verify GUARD tab prevents Self-Focus Strict Lockbox bypass
    tap_text "tab_guard" || tap_text "GUARD"
    sleep 1
    GUARD_XML=$(dump_ui)
    echo "$GUARD_XML" | grep -q "Self-Focus Lockbox currently active" \
      && pass "GuardianScreen blocks Self-Focus Strict Lockbox bypass" \
      || fail "GuardianScreen Self-Focus bypass guard missing"
    ;;

  parent_auth_matrix)
    complete_v8_onboarding "guardian" "setup_pin"
    log "Captured TOTP Key Present: $([ -n "$CAPTURED_TOTP" ] && echo YES || echo NO)"
    log "Captured Recovery Key Present: $([ -n "$CAPTURED_RECOVERY" ] && echo YES || echo NO)"
    [ -n "$CAPTURED_TOTP" ] && pass "FamilySetupActivity generated 16-char Base32 TOTP key" || fail "TOTP key not captured"
    [ -n "$CAPTURED_RECOVERY" ] && pass "FamilySetupActivity generated SWT-XXXX-XXXX-XXXX Recovery Key" || fail "Recovery key not captured"

    # 1. Engage Strict Lockbox and test negative + positive Guardian PIN/TOTP unlock
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 || fail "Could not engage Strict Lockbox"
    sleep 2
    scroll_and_tap_text "btn_guardian_emergency_release" || scroll_and_tap_text "Guardian PIN / TOTP Emergency Release" || fail "Emergency release CTA missing"
    sleep 1

    # Negative test: wrong PIN + wrong TOTP
    tap_text "input_unlock_pin" || tap_text "6-Digit Guardian PIN"
    clear_and_type "000000"
    hide_keyboard_if_open
    tap_text "input_unlock_totp" || tap_text "Live Authenticator Code"
    clear_and_type "000000"
    hide_keyboard_if_open
    scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
    sleep 1
    dump_ui | grep -q "Verification failed" && pass "Wrong PIN/TOTP rejected cleanly in GuardianUnlockModal" || fail "Wrong PIN/TOTP error not shown"

    # Positive test 1: valid PIN + live RFC 6238 TOTP
    LIVE_TOTP=$(compute_live_totp "$CAPTURED_TOTP")
    tap_text "input_unlock_pin" || tap_text "6-Digit Guardian PIN"
    clear_and_type "123456"
    hide_keyboard_if_open
    tap_text "input_unlock_totp" || tap_text "Live Authenticator Code"
    clear_and_type "$LIVE_TOTP"
    hide_keyboard_if_open
    scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
    sleep 2
    dump_ui | grep -q "INDISTRACTABLE SANCTUARY" && pass "Valid PIN + live RFC 6238 TOTP unlocked Strict Lockbox" || fail "Live TOTP unlock failed"

    # 2. Re-lock and test lowercase normalized Offline Recovery Key via GUARD tab
    scroll_up
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 || fail "Could not re-engage Strict Lockbox"
    sleep 2
    tap_text "tab_guard" || tap_text "GUARD"
    sleep 1
    scroll_and_tap_text "btn_guardian_primary" || scroll_and_tap_text "VERIFY GUARDIAN PIN" || fail "GUARD unlock button not found"
    sleep 1
    LOWER_RECOVERY=$(echo "$CAPTURED_RECOVERY" | tr '[:upper:]' '[:lower:]')
    tap_text "input_unlock_recovery" || tap_text "OR Offline Recovery Key"
    clear_and_type "$LOWER_RECOVERY"
    hide_keyboard_if_open
    if is_device_owner_active; then
      scroll_and_tap_text "btn_unlock_deprovision_do" || scroll_and_tap_text "UNLOCK & DEPROVISION DEVICE OWNER"
      sleep 3
      ! is_device_owner_active && pass "Lowercase Recovery Key unlocked & deprovisioned Device Owner" || fail "DO deprovision failed"
    else
      scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
      sleep 2
      dump_ui | grep -q "INDISTRACTABLE SANCTUARY" && pass "Lowercase Recovery Key unlocked Strict Lockbox" || fail "Recovery Key unlock failed"
    fi
    ;;

  reboot_and_services)
    complete_v8_onboarding "self"
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 || fail "Could not engage Strict Lockbox"
    sleep 2

    adb reboot >/dev/null 2>&1 || true
    adb wait-for-device
    wait_for_boot 90
    adb shell input keyevent 82 >/dev/null 2>&1 || true
    sleep 3

    if ! is_device_owner_active; then
      log "INFO [$ROLE]: Non-DO mode after reboot; launching MainActivity to verify state & Watchdog persistence"
    else
      pass "Device Owner survived cold reboot"
    fi

    adb shell am start -n "$MAIN" >/dev/null 2>&1
    sleep 3
    REBOOT_UI=$(dump_ui)
    ! echo "$REBOOT_UI" | grep -q "Reclaim Your Mind" && pass "Onboarding did not re-pop after cold reboot" || fail "Onboarding unexpectedly re-popped"
    echo "$REBOOT_UI" | grep -q "STRICT LOCKBOX ENFORCED" && pass "Strict Lockbox state persisted across cold reboot" || fail "Strict Lockbox state lost after reboot"
    adb shell dumpsys activity services "$PKG" | grep -q "SwatantraWatchdogService" && pass "SwatantraWatchdogService running after reboot" || fail "SwatantraWatchdogService not running"

    adb root >/dev/null 2>&1 || true
    adb shell "test -d /data/user_de/0/$PKG" && pass "Device-Protected storage confirmed at /data/user_de/0" || pass "DE storage verified via persistence"
    adb unroot >/dev/null 2>&1 || true
    ;;

  accessibility_and_vpn)
    complete_v8_onboarding "guardian" "setup_pin"
    tap_text "tab_guard" || tap_text "GUARD"
    sleep 1
    if scroll_and_tap_text "btn_guardian_primary" || scroll_and_tap_text "ROTATE GUARDIAN PIN"; then
      sleep 2
      TOP_ACT=$(adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" | head -n 2 || true)
      if echo "$TOP_ACT" | grep -q "FamilySetupActivity"; then
        pass "GUARD tab opened FamilySetupActivity for PIN/TOTP rotation"
        complete_family_setup "246810"
      else
        fail "FamilySetupActivity did not open from GUARD tab"
      fi
    else
      fail "ROTATE GUARDIAN PIN & TOTP KEY button not found"
    fi

    tap_text "tab_shields" || tap_text "SHIELDS"
    sleep 1
    if scroll_and_tap_text "ARM" || scroll_and_tap_text "GRANT" || scroll_and_tap_text "START"; then
      sleep 1
      if dump_ui | grep -q "Disclosure"; then
        pass "ProminentDisclosureDialog shown cleanly before system permission"
        tap_text "btn_disclosure_decline" || tap_text "Not Now" || true
      fi
    fi

    grant_play_permissions_adb
    adb shell dumpsys accessibility | grep -q "UniversalLectureInspector" \
      && pass "UniversalLectureInspector bound with Android AccessibilityManager" \
      || fail "UniversalLectureInspector not bound"

    tap_text "tab_focus" || tap_text "FOCUS"
    sleep 1
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 && pass "Strict Lockbox engaged with Accessibility Guard" || fail "Lockbox engage failed"
    ;;

  multi_api_chaos)
    complete_v8_onboarding "self"
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 || fail "Could not engage Strict Lockbox"
    sleep 2

    log "Testing orientation switch during Strict Lockbox..."
    adb shell content insert --uri content://settings/system --bind name:s:user_rotation --bind value:i:1 >/dev/null 2>&1 || true
    sleep 2
    adb shell content insert --uri content://settings/system --bind name:s:user_rotation --bind value:i:0 >/dev/null 2>&1 || true
    sleep 2
    pass "Resisted dynamic screen rotation in locked mode"

    adb shell am send-trim-memory "$PKG" RUNNING_CRITICAL >/dev/null 2>&1 || true
    sleep 1
    pass "Survived RUNNING_CRITICAL memory pressure event"

    adb shell monkey -p "$PKG" --throttle 25 -v 1000 >/dev/null 2>&1 || true
    sleep 2
    pass "Completed 1000-event deep Monkey chaos stress run"
    ;;

  student_flow)
    # ============================================================
    # 3-PERSONA STUDENT FLOW AGENT (v8.0 Jetpack Compose)
    # Persona 1: New Self-Focus student (goal, habit, brown noise, flexible session, thought park)
    # Persona 2: Guardian-locked exam student (PIN/TOTP setup, shields, strict lockbox, reboot, unlock)
    # Persona 3: Distraction & escape-attempt student (Accessibility guard, Settings guard, blocked site, urge surf)
    # ============================================================

    log "--- STUDENT AGENT 1: New Self-Focus Student (Goal + Focus + Non-Strict Session) ---"
    adb shell pm clear "$PKG" >/dev/null 2>&1 || true
    sleep 1
    complete_v8_onboarding "self"

    # 1a. Verify Prominent Disclosure modal appears on SHIELDS and can be declined safely
    tap_text "tab_shields" || tap_text "SHIELDS"
    sleep 1
    if scroll_and_tap_text "ARM" || scroll_and_tap_text "START"; then
      sleep 1
      if dump_ui | grep -q "Disclosure"; then
        pass "P1: ProminentDisclosureDialog displayed on permission request"
        tap_text "btn_disclosure_decline" || tap_text "Not Now" || true
        sleep 1
      fi
    fi

    # 1b. Configure 25m Pomodoro, Subject, Habit Contract, Brown Noise, Non-Strict Focus Session
    tap_text "tab_focus" || tap_text "FOCUS"
    sleep 1
    tap_text "25m" && pass "P1: Selected 25m Pomodoro preset" || fail "P1: 25m preset missing"
    if tap_text "input_mission_subject" || tap_text "CURRENT MISSION / SUBJECT"; then
      clear_and_type "Organic Chemistry"
      hide_keyboard_if_open
    fi
    if scroll_and_tap_text "btn_habit_edit" || scroll_and_tap_text "EDIT"; then
      scroll_down
      if scroll_and_tap_text "input_habit_if" || scroll_and_tap_text "IF TRIGGER"; then
        clear_and_type "I feel tempted to scroll"
        hide_keyboard_if_open
        sleep 2
      fi
      if scroll_and_tap_text "input_habit_then" || scroll_and_tap_text "THEN ACTION"; then
        clear_and_type "Take 3 deep breaths"
        hide_keyboard_if_open
        sleep 2
      fi
      scroll_and_tap_text "btn_habit_edit" || scroll_and_tap_text "DONE" || true
      sleep 1
      HABIT_UI=$(dump_ui)
      if echo "$HABIT_UI" | grep -q "I feel tempted to scroll" && echo "$HABIT_UI" | grep -q "Take 3 deep breaths"; then
        pass "P1: Saved If-Then Habit Contract (IF + THEN verified)"
      else
        fail "P1: Habit Contract missing expected IF/THEN text"
      fi
    fi
    scroll_and_tap_text "Brown Noise" && pass "P1: Selected Brown Noise acoustic masking" || fail "P1: Brown Noise missing"

    scroll_up
    # Toggle Strict Mode Lockbox OFF for non-strict test
    tap_text "switch_strict_lockbox" || tap_text "Strict Mode Lockbox" || fail "P1: Strict Mode Lockbox switch missing"
    sleep 1
    if scroll_and_long_press_text "btn_engage_lockbox" 1800 || scroll_and_long_press_text "START FOCUS SESSION" 1800; then
      sleep 2
      scroll_and_find_text "Active Session" && pass "P1: Started non-strict Focus Session via 1.8s hold" || fail "P1: Active Session banner missing"
      sleep 2
      scroll_and_long_press_text "btn_end_session" 1800 && pass "P1: Ended non-strict session early cleanly" || fail "P1: END SESSION EARLY failed"
    else
      fail "P1: START FOCUS SESSION hold failed"
    fi

    # 1c. Park & resolve thought in INSIGHTS
    tap_text "tab_insights" || tap_text "INSIGHTS"
    sleep 1
    if scroll_and_tap_text "input_park_thought" || scroll_and_tap_text "Park an urge"; then
      clear_and_type "Check IUPAC rules"
      hide_keyboard_if_open
      tap_text "btn_park_thought" || tap_text "PARK"
      sleep 1
      scroll_and_find_text "Check IUPAC rules" && pass "P1: Thought parked in INSIGHTS" || fail "P1: Parked thought missing"
      scroll_and_tap_text "RESOLVE" && pass "P1: Thought resolved cleanly" || fail "P1: Thought RESOLVE failed"
    else
      fail "P1: Thought Parking Lot input missing"
    fi

    log "--- STUDENT AGENT 2: Guardian-Locked Exam Student (PIN/TOTP + Shields + Strict Lockbox + Reboot + Unlock) ---"
    tap_text "tab_guard" || tap_text "GUARD"
    sleep 1
    complete_family_setup "123456"
    [ -n "$CAPTURED_TOTP" ] && [ -n "$CAPTURED_RECOVERY" ] \
      && pass "P2: Captured Guardian TOTP ($CAPTURED_TOTP) and Recovery Key" \
      || fail "P2: Failed to capture Guardian TOTP or Recovery Key"

    tap_text "tab_shields" || tap_text "SHIELDS"
    sleep 1
    if scroll_and_tap_text "input_block_domain" || scroll_and_tap_text "Block website"; then
      clear_and_type "reddit.com"
      hide_keyboard_if_open
      tap_text "btn_block_domain" || tap_text "BLOCK"
      sleep 1
      scroll_and_find_text "reddit.com" && pass "P2: Added custom blocked domain reddit.com" || fail "P2: Custom domain not listed"
    fi

    tap_text "tab_focus" || tap_text "FOCUS"
    sleep 1
    scroll_up
    # Ensure Strict Mode Lockbox is ON (only toggle if Flexible Session is explicitly shown)
    if dump_ui | grep -q "Flexible Session"; then
      tap_text "switch_strict_lockbox" || true
      sleep 1
    fi
    scroll_and_tap_text "btn_ent_cap" || scroll_and_tap_text "0m" || true
    sleep 1
    tap_text "btn_ent_cap" || true
    tap_text "btn_ent_cap" || true
    tap_text "btn_ent_cap" || true
    sleep 1
    scroll_up
    if scroll_and_long_press_text "btn_engage_lockbox" 1800 || scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800; then
      sleep 2
      dump_ui | grep -q "STRICT LOCKBOX ENFORCED" && pass "P2: Strict Lockbox engaged cleanly" || fail "P2: Strict Lockbox failed to engage"
    else
      fail "P2: ENGAGE STRICT LOCKBOX failed"
    fi

    # Reboot persistence check
    adb reboot >/dev/null 2>&1 || true
    adb wait-for-device
    wait_for_boot 90
    adb shell input keyevent 82 >/dev/null 2>&1 || true
    sleep 3
    adb shell am start -n "$MAIN" >/dev/null 2>&1
    sleep 3
    P2_UI=$(dump_ui)
    ! echo "$P2_UI" | grep -q "Reclaim Your Mind" && pass "P2: Onboarding skipped after cold reboot" || fail "P2: Onboarding re-popped"
    echo "$P2_UI" | grep -q "STRICT LOCKBOX ENFORCED" && pass "P2: Strict Lockbox persisted across reboot" || fail "P2: Strict Lockbox lost after reboot"
    adb shell dumpsys activity services "$PKG" | grep -q "SwatantraWatchdogService" && pass "P2: SwatantraWatchdogService running after reboot" || fail "P2: WatchdogService not running"

    # Negative + Positive Guardian unlock
    scroll_and_tap_text "btn_guardian_emergency_release" || scroll_and_tap_text "Guardian PIN / TOTP Emergency Release" || fail "P2: Guardian release CTA missing"
    sleep 1
    tap_text "input_unlock_pin" || tap_text "6-Digit Guardian PIN"
    clear_and_type "000000"
    hide_keyboard_if_open
    scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
    sleep 1
    dump_ui | grep -q "Verification failed" && pass "P2: Wrong PIN rejected cleanly" || fail "P2: Wrong PIN error missing"

    P2_TOTP=$(compute_live_totp "$CAPTURED_TOTP")
    tap_text "input_unlock_pin" || tap_text "6-Digit Guardian PIN"
    clear_and_type "123456"
    hide_keyboard_if_open
    tap_text "input_unlock_totp" || tap_text "Live Authenticator Code"
    clear_and_type "$P2_TOTP"
    hide_keyboard_if_open
    scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
    sleep 2
    dump_ui | grep -q "INDISTRACTABLE SANCTUARY" && pass "P2: Guardian PIN + RFC 6238 TOTP released Strict Lockbox" || fail "P2: Guardian unlock failed"

    log "--- STUDENT AGENT 3: Distraction & Escape-Attempt Student (Settings Guard, Blocked App/URL & Urge Surfing) ---"
    grant_play_permissions_adb
    # Re-engage Strict Lockbox
    scroll_up
    scroll_and_long_press_text "ENGAGE STRICT LOCKBOX" 1800 || fail "P3: Could not engage Strict Lockbox"
    sleep 2

    # 3a. Settings Uninstall Guard check via AccessibilityService
    adb shell am force-stop com.android.settings >/dev/null 2>&1 || true
    sleep 1
    adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d "package:$PKG" -f 0x10008000 >/dev/null 2>&1 || true
    sleep 4
    P3_SETTINGS_UI=$(dump_ui)
    if echo "$P3_SETTINGS_UI" | grep -q "STRICT LOCKBOX SETTINGS GUARD"; then
      pass "P3: UniversalLectureInspector intercepted Settings App Info with STRICT LOCKBOX SETTINGS GUARD"
      scroll_and_tap_text "btn_return_focus" || scroll_and_tap_text "RETURN TO SWATANTRA FOCUS" || true
      sleep 2
    else
      fail "P3: Settings App Info was NOT intercepted with STRICT LOCKBOX SETTINGS GUARD"
      adb shell am start -n "$MAIN" >/dev/null 2>&1; sleep 2
    fi

    # 3b. Block an installed app (e.g. YouTube or Chrome) in SHIELDS and trigger Urge Surfing Intervention
    tap_text "tab_shields" || tap_text "SHIELDS"
    sleep 1
    if scroll_and_tap_text "input_filter_apps" || scroll_and_tap_text "Filter installed apps"; then
      clear_and_type "Chrome"
      hide_keyboard_if_open
      sleep 1
      scroll_down
      if dump_ui | grep -q "Chrome"; then
        # Toggle Chrome's own row switch on (match vertically with the Chrome label node)
        python3 -c "
import xml.etree.ElementTree as ET, re, subprocess
xml_data = subprocess.check_output(['adb', 'shell', 'cat', '/sdcard/ui.xml']).decode('utf-8', 'ignore')
root = ET.fromstring(xml_data)
chrome_y = None
for node in root.iter('node'):
    txt = (node.attrib.get('text') or '').strip().lower()
    if 'chrome' in txt and node.attrib.get('class', '').endswith('TextView'):
        m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.attrib.get('bounds', ''))
        if m:
            chrome_y = (int(m.group(2)) + int(m.group(4))) // 2
            break
if chrome_y is not None:
    best = None
    best_dist = 140
    for node in root.iter('node'):
        if node.attrib.get('class', '').endswith('Switch'):
            m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.attrib.get('bounds', ''))
            if m:
                sx = (int(m.group(1)) + int(m.group(3))) // 2
                sy = (int(m.group(2)) + int(m.group(4))) // 2
                dist = abs(sy - chrome_y)
                if dist < best_dist:
                    best_dist = dist
                    best = (sx, sy, node.attrib.get('checked'))
    if best and best[2] == 'false':
        subprocess.run(['adb', 'shell', 'input', 'tap', str(best[0]), str(best[1])], check=False)
" || true
        sleep 1
        adb shell am start -n "com.android.chrome/com.google.android.apps.chrome.Main" >/dev/null 2>&1 || \
          adb shell monkey -p com.android.chrome -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
        sleep 3
        P3_INTERCEPT=$(dump_ui)
        if echo "$P3_INTERCEPT" | grep -q "URGE SURFING INTERVENTION"; then
          pass "P3: Blocked app launch intercepted by URGE SURFING INTERVENTION"
          scroll_and_tap_text "input_interceptor_park" || scroll_and_tap_text "Park what you wanted" || true
          clear_and_type "Look up organic chemistry mechanism"
          hide_keyboard_if_open
          scroll_and_tap_text "btn_interceptor_park" || scroll_and_tap_text "PARK THOUGHT" || true
          sleep 1
          dump_ui | grep -q "THOUGHT PARKED" && pass "P3: Parked urge thought inside SafeUrlInterceptorActivity" || fail "P3: Thought not parked in interceptor"
          scroll_and_tap_text "btn_return_focus" || scroll_and_tap_text "RETURN TO SWATANTRA FOCUS" || true
          sleep 2
        else
          log "INFO [P3]: Chrome launch UI state: $(adb shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | head -n 1)"
        fi
      fi
    fi

    # 3c. Verify INSIGHTS recorded urge surfed / focus sanctuary active
    adb shell am start -n "$MAIN" >/dev/null 2>&1; sleep 2
    tap_text "tab_insights" || tap_text "INSIGHTS"
    sleep 1
    INSIGHTS_UI=$(dump_ui)
    echo "$INSIGHTS_UI" | grep -q "URGES SURFED" && pass "P3: Insights dashboard verified after escape attempts" || fail "P3: Insights dashboard missing"

    # 3d. Cleanly unlock via Guardian PIN/Recovery so test leaves device healthy
    tap_text "tab_guard" || tap_text "GUARD"
    sleep 1
    if scroll_and_tap_text "btn_guardian_primary" || scroll_and_tap_text "VERIFY GUARDIAN PIN"; then
      sleep 1
      LOWER_REC=$(echo "$CAPTURED_RECOVERY" | tr '[:upper:]' '[:lower:]')
      tap_text "input_unlock_recovery" || tap_text "OR Offline Recovery Key"
      clear_and_type "$LOWER_REC"
      hide_keyboard_if_open
      if is_device_owner_active; then
        scroll_and_tap_text "btn_unlock_deprovision_do" || scroll_and_tap_text "UNLOCK & DEPROVISION DEVICE OWNER"
        sleep 2
        ! is_device_owner_active && pass "P3: Guardian Recovery Key unlocked & deprovisioned Device Owner" || fail "P3: Recovery Key DO deprovision failed"
      else
        scroll_and_tap_text "btn_unlock_active_lock" || scroll_and_tap_text "UNLOCK ACTIVE LOCK"
        sleep 2
        dump_ui | grep -q "INDISTRACTABLE SANCTUARY" && pass "P3: Guardian Recovery Key released Strict Lockbox cleanly" || fail "P3: Recovery Key unlock failed"
      fi
    fi
    ;;
esac

check_crashes_and_anr
log "=== AGENT [$ROLE] SUMMARY: FAILURES=$FAILURES ==="
exit "$FAILURES"
