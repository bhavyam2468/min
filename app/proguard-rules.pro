# The Spotify library mentions classes it only uses when they are there (its Jackson mapper; min uses the Gson one) and annotations that never ship.
-dontwarn com.fasterxml.jackson.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.spotify.base.annotations.**
-dontwarn javax.annotation.**

# Errors keep their names, so a log from a public build can be read.
-keepnames class * extends java.lang.Throwable
