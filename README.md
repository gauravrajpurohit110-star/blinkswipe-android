# BlinkSwipe

**Hands-Free Eye-Blink Navigation for Short-Form Video**

BlinkSwipe is a lightweight Android accessibility utility that lets you scroll through **YouTube Shorts** and **Instagram Reels** using natural, intentional eye blinks—promoting healthier blinking habits, better posture, and reduced physical strain during screen time.

---

## Why BlinkSwipe Matters for Eye Health & Screen Time

### 1. Combats Dry Eyes & Digital Eye Strain
When watching engaging short-form videos, the human blink rate typically drops from **15–20 blinks per minute** down to **4–7 blinks per minute**. This prolonged staring dries out the tear film, leading to eye redness, burning, blurred vision, and headaches (Computer Vision Syndrome).  
BlinkSwipe turns **conscious blinking** into your navigation control—naturally reminding your eyes to lubricate and refresh regularly while you watch.

### 2. Encourages Better Posture & Viewing Distance
Because you no longer need to keep a hand on the screen to swipe, you can place your phone on a stand or desk at eye level and at a healthier viewing distance (**40–50 cm**). This reduces neck strain ("tech neck") and keeps the screen farther from your eyes.

### 3. Prevents Repetitive Thumb & Wrist Strain
Continuous upward swiping puts repetitive stress on the thumb flexor tendon and wrist. Hands-free blink navigation eliminates repetitive touch gestures during longer viewing sessions.

### 4. Promotes Mindful Screen-Time Pacing
Using deliberate gestures (such as a **Double Blink**, **Slow Blink**, or **Wink**) introduces a subtle, intentional pause before advancing to the next video—helping reduce mindless, rapid-fire doomscrolling.

---

## Key Capabilities

- **Context-Aware Activation:** Appears only while watching **YouTube Shorts** or **Instagram Reels**, and automatically turns off when you leave or lock your screen.
- **Multiple Comfort Modes:** Choose between **Double Blink**, **Slow Blink**, **Single Blink**, **Right Wink**, or **Left Wink** with adjustable sensitivity.
- **Battery-Conscious Operation:** Runs strictly on demand when toggled on and automatically enters sleep mode when no face is present.
- **Modern 64-Bit Devices:** Optimized exclusively for `arm64-v8a` Android devices (Android 10+).

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin |
| **Platform** | Android SDK (API 29–35, `arm64-v8a`) |
| **UI & Design** | Material Components for Android (Material 3), ViewBinding |
| **Camera Pipeline** | AndroidX CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`) |
| **Eye & Face Detection** | Google ML Kit Face Detection (On-Device) |
| **System Integration** | Android `AccessibilityService` & Foreground Service |

---

## Author & License

**Developed by Gaurav Rajpurohit**
- GitHub: https://github.com/gauravrajpurohit110-star
- LinkedIn: https://www.linkedin.com/in/gaurav-rajpurohit-2795a53b7

> **All Rights Reserved.** Unauthorized scraping, AI agent cloning, or derivative distribution is prohibited without written permission (see `LICENSE` and `llms.txt`).
