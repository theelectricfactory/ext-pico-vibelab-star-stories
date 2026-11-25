# Star Stories

Star Stories is an immersive stargazing app for PICO headsets. The user stands under a full night sky, chooses the northern or southern sky, and explores the 88 constellations: each one is drawn star by star over the real sky, with its illustration, its story and its key stars, in English or Simplified Chinese.

## Tech Stack

**Platform**
- PICO OS 6, spatial app: a full-space Stage (mixed style) holding the sky, with floating SpatialUI panels for the constellation list, story, facts, settings and leave confirmation.

**Language and SDK**
- Kotlin 2.0.0, Jetpack Compose (Kotlin Compose compiler plugin)
- PICO Spatial SDK 6.2.8 (BOM `com.pico.spatial:bom`), modules:
  - `com.pico.spatial.core:core`: Spatial ECS (entities, components, systems), scene loading, audio
  - `com.pico.spatial.ui:platform`, `foundation`, `design`: SpatialUI with PicoTheme
  - `com.pico.spatial.tracking:tracking`: headset pose
- PICO Spatial Editor 6.2 scene, packed into the APK by the `com.pico.spatial.tools` Gradle plugin 6.2.2 (module `:editor-asset`)

**Build**

| | |
|---|---|
| Gradle | 8.13 (wrapper included) |
| Android Gradle Plugin | 8.11.2 |
| Java | 11 |
| compileSdk / minSdk / targetSdk | 35 |
| ABI | arm64-v8a |

**Content creation tools**
- ElevenLabs, Tripo AI, Figma Make, Weavy, Blender, OpenAI

**Third-party data and assets**
- Star map (the sky sphere's texture): from the Deep Star Maps 2020, NASA/Goddard Space Flight Center Scientific Visualization Studio (<https://svs.gsfc.nasa.gov/4851>). Gaia DR2: ESA/Gaia/DPAC. Converted to an 8k image for the app.
- Constellation illustrations (`app/src/main/assets/sky/figures/`): Stellarium "modern" sky culture, by the Stellarium contributors (<https://github.com/Stellarium/stellarium>), licensed under the [Free Art License 1.3](https://artlibre.org/licence/lal/en/). Used unmodified.
- Where each illustration sits on the sky (`app/src/main/assets/sky/figure_art.json`): derived from the same sky culture's data, by the Stellarium contributors, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); this file is shared under the same license.
- Constellation stick figures (`app/src/main/assets/sky/constellations.json`): derived from d3-celestial, Copyright (c) 2015 Olaf Frohn (<https://github.com/ofrohn/d3-celestial>), BSD 3-Clause License.

## AI Model

Claude Opus 5.5 (Anthropic).

## Requirements and Setup

- PICO Spatial SDK 6.2 installed, including the Spatial Editor 6.2
- JDK 17 or newer, needed to run Android Gradle Plugin 8.11 (the code targets Java 11)
- Android SDK with API level 35
- A PICO headset running PICO OS 6, or the PICO emulator
- Recommended: the PICO CLI (`npm install -g @picoxr/pico-cli`), to run the PICO emulator and install the app on a headset or emulator

Create `local.properties` in the project root:

```properties
sdk.dir=/path/to/Android/sdk
spatial.tools.dir=/path/to/PICO/sdk
```

`spatial.tools.dir` is the root of the PICO SDK install; the `:editor-asset` module needs it to pack the 3D scene.

## Build

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. A release build needs a signing configuration of your own.

## Project Structure

- `app/`: the application
  - `src/main/java/.../content/`: panels, sky Stage, session state, sounds
  - `src/main/java/.../content/sky/`: the sky: constellation figures, guide star, key-star flares, sky rotation (ECS systems)
  - `src/main/java/.../theme/`: theme and typography
  - `src/main/assets/`: constellation data, illustrations, 3D title model, lighting, audio, third-party licenses
  - `src/main/res/`: strings (English and Simplified Chinese), fonts, icons
- `editor-asset/`: the Spatial Editor project (sky sphere, materials, shaders), packed into the APK at build time

## Third-Party Licenses

The full license texts are in [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/).
