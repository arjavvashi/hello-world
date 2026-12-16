# Eye Redness Meter (Android)

Measures how red the white of the eye (sclera) is from a photo.

**Install:** copy `EyeRedness.apk` to your phone, open it, and allow "Install unknown apps" when asked.

**Use:** take or choose a close-up photo of one eye → drag/pinch so the yellow oval covers only the white of the eye → tap **Measure** → **Save to history** to track over time.

**How it works:** every pixel in the oval is converted to CIELAB. Dark pixels (iris, lashes, shadow) are ignored. The score (0–100) combines the mean red tint (a*) of the eye white (60%) with the share of clearly red pixels, i.e. vessels (40%). 0–24 clear, 25–49 mild, 50–74 moderate, 75–100 severe. Lighting affects the score, so use the same light each time.

Not a medical device.

**Build:** `./gradlew assembleRelease` (needs the Android SDK: platform 35, build-tools 34).
