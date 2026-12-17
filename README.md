# Star Stories

Star Stories is an immersive stargazing app for PICO headsets. The user stands under a full night sky, chooses the northern or southern sky, and explores the 88 constellations: each one is drawn star by star over the real sky, with its illustration, its story and its key stars, in English or Simplified Chinese.

Star Stories is made to be published on **PICO VibeLab**.

## Features

- **Two skies:** the northern or the southern sky, each with the constellations visible from it. The choice can be changed at any time.
- **Constellations drawn as you look at them:** pick one from the list, or search all 88 by name, and it is drawn when you look its way. "Show me" turns the sky to bring it in front of you.
- **A guide star:** if you have not found the constellation, a wisp of aurora light, with spatial sound, leads your eyes to it.
- **A sky you can turn:** drag it in any direction to explore it or to bring up a constellation lying low.
- **Stories and key stars:** each constellation's meaning, a curious fact and its most notable stars, which light up on the sky and can be hidden.
- **Panels you can move:** drag the bar under the panels to place them where you like.
- **Settings:** language, and separate volumes for music and effects. They are saved on the device.

The app asks for no permissions.

## Tech Stack

**Platform**
- PICO OS 6, spatial app: a full-space Stage (mixed style) holding the sky, with floating SpatialUI panels for the constellation list, story, facts, settings and leave confirmation.

**Language and SDK**
- Kotlin 2.0.0, Jetpack Compose (Kotlin Compose compiler plugin)
- PICO Spatial SDK 6.2.8 (BOM `com.pico.spatial:bom`), modules:
  - `com.pico.spatial.core:core`: Spatial ECS (entities, components, systems), scene loading, audio
  - `com.pico.spatial.ui:platform`, `foundation`, `design`: SpatialUI with PicoTheme
  - `com.pico.spatial.tracking:tracking`: headset pose
- A 3D scene made in PICO Spatial Editor 6.2 and included already packed (`app/src/main/assets/editor-asset.bundle`), so the build does not need the Editor

**Build**

| | |
|---|---|
| Gradle | 8.13 (wrapper included) |
| Android Gradle Plugin | 8.13.2 |
| Java | 11 (source and target compatibility) |
| compileSdk / minSdk / targetSdk | 35 |
| ABI | arm64-v8a |
| Application ID | `com.theelectricfactory.vibelab.starstories` |
| Version | 1.0 (version code 1) |

**Content creation tools**
- ElevenLabs, Tripo AI, Figma Make, Weavy, Blender, OpenAI

**Third-party data and assets**
- Star map (the sky sphere's texture): from the Deep Star Maps 2020, NASA/Goddard Space Flight Center Scientific Visualization Studio (<https://svs.gsfc.nasa.gov/4851>). Gaia DR2: ESA/Gaia/DPAC. Converted to an 8k image for the app.
- Constellation illustrations (`app/src/main/assets/sky/figures/`): Stellarium "modern" sky culture, by the Stellarium contributors (<https://github.com/Stellarium/stellarium>), for every constellation but Serpens, which has none. Licensed under the [Free Art License 1.3](https://artlibre.org/licence/lal/en/). Used unmodified.
- Where each illustration sits on the sky (`app/src/main/assets/sky/figure_art.json`): derived from the same sky culture's data, by the Stellarium contributors, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); this file is shared under the same license.
- Constellation stick figures (`app/src/main/assets/sky/constellations.json`): derived from d3-celestial, Copyright (c) 2015 Olaf Frohn (<https://github.com/ofrohn/d3-celestial>), BSD 3-Clause License.

## AI Model

Claude Opus 5.5 (Anthropic).

## Requirements and Setup

- JDK 17 to 23, needed to run Gradle 8.13 and the Android Gradle Plugin (the code targets Java 11)
- Android SDK with API level 35
- An internet connection for the first build: Gradle downloads the PICO Spatial SDK from a public Maven repository
- To run the app: a PICO headset with PICO OS 6, or the PICO emulator
- Recommended: the PICO CLI (`npm install -g @picoxr/pico-cli`), to run the PICO emulator and install the app on a headset or emulator

Create `local.properties` in the project root:

```properties
sdk.dir=/path/to/Android/sdk
```

## Build

For testing:

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/` and can be installed on a headset or the emulator.

For publishing:

```bash
./gradlew assembleRelease
```

It produces an unsigned APK, `app/build/outputs/apk/release/app-release-unsigned.apk`, which PICO signs.

The packed 3D scene is already in the repository, so neither build needs Spatial Editor.

## Project Structure

- `app/`: the application
  - `src/main/java/.../content/`: panels, sky Stage, session state, sounds
  - `src/main/java/.../content/sky/`: the sky: constellation figures, guide star, key-star flares, sky rotation (ECS systems)
  - `src/main/java/.../theme/`: theme and typography
  - `src/main/assets/`: the packed 3D scene, constellation data, illustrations, 3D title model, lighting, audio, third-party licenses
  - `src/main/res/`: strings (English and Simplified Chinese), fonts, icons
- `editor-asset/`: the source of the 3D scene, a Spatial Editor project (sky sphere, platform, materials, shaders). It is not part of the build: it is only needed to edit the scene, which then has to be packed again into `app/src/main/assets/`

## Third-Party Licenses

The full license texts are in [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/).
