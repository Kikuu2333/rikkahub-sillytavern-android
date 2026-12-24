# Keep this one mutable switch observable for the optimized device trial.
-keep class androidx.compose.ui.ComposeUiFlags {
    public static boolean isBypassUnfocusableComposeViewEnabled;
}
