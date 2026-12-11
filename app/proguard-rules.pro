# R8 keep rules for Crystalhold. Keep this file small and narrow: every rule here stops R8 from shrinking or renaming something.
# Activities, the manifest components and the libraries' own rules (Billing, Ads, UMP, Firebase, Play Core) come
# with the default optimize file and the libraries' consumer rules, so nothing is repeated here.

# --- JavaScript bridge -------------------------------------------------------------------------------------------
# The game calls window.AndroidApp.<name>(). WebView looks these methods up by name at run time (reflection) and only
# accepts methods that still carry the @JavascriptInterface annotation. R8 cannot see that, so without this rule it
# would rename or remove them and the page would get "AndroidApp.xxx is not a function".
-keepclassmembers class com.crystalhold.td.MainActivity$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
# R8 full mode keeps an attribute only where a rule names it, so keep the runtime annotations explicitly.
-keepattributes RuntimeVisibleAnnotations

# --- Readable crash reports --------------------------------------------------------------------------------------
# Keep line numbers; the renamed names are translated back with the mapping.txt that Play stores with each release.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
