# Keep Active Play-Store & Swatantra Core Entry Points
-keep class in.swatantra.focus.SwatantraApp { *; }
-keep class in.swatantra.focus.ui.MainActivity { *; }
-keep class in.swatantra.focus.ui.FamilySetupActivity { *; }
-keep class in.swatantra.focus.ui.SafeUrlInterceptorActivity { *; }
-keep class in.swatantra.focus.dpc.SwatantraAdminReceiver { *; }
-keep class in.swatantra.focus.watchdog.SwatantraWatchdogService { *; }
-keep class in.swatantra.focus.network.SafeStudyDnsVpnService { *; }
-keep class in.swatantra.focus.lecture.UniversalLectureInspector { *; }
-keep class in.swatantra.focus.widget.SwatantraFocusWidget { *; }

# Keep Pure Kotlin Core Modules & Models for R8 Verification
-keep class in.swatantra.focus.classifier.FourBucketClassifier { *; }
-keep class in.swatantra.focus.classifier.FourBucketClassifierKt { *; }
-keep class in.swatantra.focus.classifier.FocusBucketClassifier { *; }
-keep class in.swatantra.focus.classifier.StrictPlayStoreAppVerifier { *; }
-keep class in.swatantra.focus.ota.FastOtaUpdater { *; }
-keep class in.swatantra.focus.ui.onboarding.DisclosureType { *; }
-keep class in.swatantra.focus.ledger.MonotonicDualClockLedger { *; }
-keep class in.swatantra.focus.ledger.FocusSanctuaryStore { *; }
-keep class in.swatantra.focus.dpc.AtomicDeprovisionManager { *; }
-keep class in.swatantra.focus.dpc.ParentTotpAuthenticator { *; }
-keep class in.swatantra.focus.network.DnsPacketCodec { *; }
-keep class in.swatantra.focus.network.AdultDomainCatalog { *; }
-keep class in.swatantra.focus.audio.FocusAudioEngine { *; }
-keep class in.swatantra.focus.stats.UsageInsightsRepository { *; }

# Compose stability
-dontwarn androidx.compose.**
-dontwarn org.jetbrains.kotlin.**
