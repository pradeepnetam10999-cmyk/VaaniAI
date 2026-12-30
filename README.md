# VaaniAI · वाणी असिस्टेंट (Android App)

> 📲 **APK डाउनलोड करें (Android फोन के लिए — arm64-v8a + armeabi-v7a):** [VaaniAI-debug.apk डाउनलोड करें](https://github.com/pradeepnetam10999-cmyk/VaaniAI/raw/main/apk/VaaniAI-debug.apk) (या [apk/VaaniAI-debug.apk](apk/VaaniAI-debug.apk) खोलकर *Download raw file* दबाएं)

**VaaniAI** एक हिंदी-फर्स्ट Android असिस्टेंट ऐप है जो **आवाज़ (Speech)** और **टैप (Floating Bubble)** दोनों से चलता है, बैकग्राउंड में काम करता है, और किसी भी ऐप के ऊपर **लिखे शब्दों के ठीक ऊपर हिंदी अनुवाद** दिखाता है।

## मुख्य फीचर्स

1. **बैकग्राउंड फ्लोटिंग बबल (`VaaniOverlayService`)**
   - किसी भी ऐप के ऊपर किनारे पर चिपकने वाला (edge-snapping) ड्रैगेबल बबल।
   - एक टैप में क्विक पैनल: **बोलकर कमांड**, **हिंदी ओवरले**, **बोलकर समझाएं**, **फोटो OCR**, **बोलकर लिखें**, **स्लीप मोड**।
   - नोटिफिकेशन में भी शॉर्टकट बटन (`बोलें` / `हिंदी अनुवाद` / `रोकें`)।

2. **स्क्रीन के शब्दों के ठीक ऊपर हिंदी अनुवाद (`TranslationOverlayView`)**
   - `AccessibilityService` से हर दृश्यमान शब्द और उसके सटीक `Rect` कोऑर्डिनेट पढ़ता है।
   - `WindowManager` पर क्लिक-थ्रू `Canvas` ओवरले में ऑटो-साइज़ हिंदी कार्ड सीधे मूल शब्दों के ऊपर बनाता है।
   - स्क्रॉल करने पर अपने आप अपडेट (डिबाउंस्ड रिफ्रेश)।
   - **फोटो / मीम / गेम OCR मोड** (`OcrEngine`): Android 11+ (API 30+) पर `takeScreenshot()` + **Google ML Kit Text Recognition** से इमेज के अंदर लिखे टेक्स्ट को पढ़कर उसके ऊपर हिंदी लिखता है।

3. **बोलकर सुनाना व समझाना (`ScreenNarrator` + `SpeakerEngine`)**
   - हिंदी `TextToSpeech` (`hi-IN`) से स्क्रीन पर लिखे शब्दों का अनुवाद और सार ("स्क्रीन पर क्या चल रहा है?") बोलकर सुनाता है।

4. **किसी भी ऐप को खोलना, टाइप करना और कंट्रोल करना**
   - `AppLauncher`: देवनागरी/हिंदी + अंग्रेज़ी नामों की फ़ज़ी मैचिंग (जैसे: `"यूट्यूब खोलो"`, `"व्हाट्सएप ओपन करो"`).
   - `VaaniAccessibilityService`: किसी भी टेक्स्ट बॉक्स में टाइप (`ACTION_SET_TEXT` + क्लिपबोर्ड पेस्ट फ़ॉलबैक), `"लिखकर भेजो ..."`, बटन पर टैप (`"सेंड दबाओ"`), स्क्रॉल, बैक, होम, रीसेंट्स, नोटिफिकेशन।

5. **सोचने वाला दिमाग (`AiBrainClient`) व स्लीप मोड**
   - ऑफ़लाइन स्मार्ट कमांड पार्सर, कैलकुलेटर, समय/तारीख, टॉर्च।
   - सेटिंग्स में अपनी **Gemini API Key** जोड़ने पर गहरे सवालों के हिंदी जवाब और इंसानों जैसी स्क्रीन व्याख्या।
   - `"सो जाओ"` से स्लीप मोड, `"जाग जाओ"` या बबल टैप से फिर सक्रिय।

## इंस्टॉलेशन (फोन पर)

1. तैयार APK फ़ाइल: `VaaniAI-debug.apk` (`app/build/outputs/apk/debug/app-debug.apk`)।
2. इसे अपने Android फोन (Android 8.0 / API 26 या नया) में कॉपी करके इंस्टॉल करें ("Install unknown apps" की अनुमति दें)।
3. ऐप खोलकर एक बार ये अनुमतियाँ चालू करें:
   - **Microphone** (आवाज़ सुनने के लिए)
   - **Display Over Other Apps** (फ्लोटिंग बबल व हिंदी ओवरले के लिए)
   - **Accessibility Service** → `VaaniAI · स्क्रीन नियंत्रण और हिंदी अनुवाद` (स्क्रीन पढ़ने, ऐप में लिखने और टैप करने के लिए)
   - **ऑफ़लाइन हिंदी मॉडल (~30 MB)** → ऐप के अंदर "डाउनलोड" दबाएं (Google ML Kit मुफ़्त मॉडल)

## प्रोजेक्ट संरचना

- `app/src/main/java/com/vaaniai/assistant/core/`
  - `AppLauncher.kt`, `CommandParser.kt`, `TranslatorEngine.kt`, `OcrEngine.kt`, `AiBrainClient.kt`, `ScreenNarrator.kt`, `SpeechController.kt`, `SpeakerEngine.kt`, `MathEvaluator.kt`
- `app/src/main/java/com/vaaniai/assistant/service/`
  - `VaaniAccessibilityService.kt`, `VaaniOverlayService.kt`, `TranslationOverlayView.kt`, `BootReceiver.kt`
- `app/src/main/java/com/vaaniai/assistant/ui/`
  - `MainActivity.kt`, `SettingsActivity.kt`, `GuideActivity.kt`

## दोबारा बिल्ड करने की कमांड

```bash
cd VaaniAI
gradle assembleDebug --no-daemon
```

> **नोट (Android 13/14+):** Sideloaded APK में Accessibility चालू करते समय अगर "Restricted setting" दिखे, तो **Phone Settings → Apps → VaaniAI → ऊपर ⋮ मेन्यू → Allow restricted settings** दबाएं, फिर Accessibility में जाकर VaaniAI चालू करें।
