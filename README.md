# 🚀 Tamil AI Keyboard

A smart custom Android keyboard built with Kotlin that features **Tamil/Tanglish phonetic typing** and an **AI Magic Button** to instantly polish your Tanglish/Tamil text into professional, grammatically correct English using the Free Groq API (or Gemini API).

---

## 📱 How to Download the APK (Without Android Studio!)

Since you don't have Android Studio installed on your PC, GitHub Actions automatically builds the APK for you in the cloud! Follow these steps to download your `app-debug.apk`:

1. **Go to your GitHub Repository:**
   [https://github.com/ramakrishnanece40-hue/TamilAiKeyboard](https://github.com/ramakrishnanece40-hue/TamilAiKeyboard)

2. **Click on the Actions Tab:**
   At the top of the repository page (right next to *Code*, *Issues*, *Pull requests*), click on the **Actions** tab.
   *(Or direct link: [https://github.com/ramakrishnanece40-hue/TamilAiKeyboard/actions](https://github.com/ramakrishnanece40-hue/TamilAiKeyboard/actions))*

3. **Select the Latest Workflow Run:**
   Click on the latest workflow run (e.g., *"Build Android APK"* or *"Add comprehensive README"*).

4. **Download the APK Artifact:**
   Scroll down to the bottom of the workflow run summary page to find the **Artifacts** section. Click on **`app-debug.apk`** to download the ZIP containing your Android app installer!

5. **Install on Phone:**
   Extract the downloaded zip, transfer `app-debug.apk` to your Android phone, and install it.

---

## 🛠️ Features
- **Native Android InputMethodService**: Smooth, responsive QWERTY keyboard layout.
- **AI Magic Polish**: Translate informal Tanglish/Tamil into polished English on the fly using Groq API (`llama3-8b-8192`).
- **Easy Setup App (`MainActivity`)**: Toggle keyboard permissions and save your Groq API key securely.
