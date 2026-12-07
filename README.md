<div align="center">

# Kura

**An offline image sorter for Android.**
It watches your download folders, sorts new images into collections on the phone, and asks you only about the ones it is unsure of.

[![License](https://img.shields.io/github/license/Errnolink/kura?style=flat-square)](LICENSE)
![Android 15+](https://img.shields.io/badge/Android-15%2B-3DDC84?style=flat-square&logo=android&logoColor=white)

<img src="docs/images/hero.png" alt="Kura: the home screen with the scan bar filling, the Sift deck, and the duplicate finder" width="100%">

</div>

## What it does

- **Watches folders.** Pick the folders your browser, Discord or art apps save into. Kura sorts new images there by itself, or when you tap Scan.
- **Dry run first.** By default nothing moves. Kura stages its choices; you approve them, and every move can be undone.
- **Asks when unsure.** Close calls, memes and anything sensitive go to **Sift**, a deck you flick through: right accepts Kura's guess, left takes its second guess, up skips.
- **Finds duplicates.** Kura compares the embeddings it already keeps and groups exact and near copies (re-saved, recompressed, lightly cropped or recoloured), keeping the largest.
- **Learns from your answers.** Each answer becomes a nearest-neighbour example on the phone, so the next similar image sorts itself.
- **Private collection.** One collection is locked behind your fingerprint and hidden from other gallery apps.
- **Your model, your classes.** Bring your own fine-tuned model or train a small head for your own collections in a few minutes (see below).
- **Nothing leaves the phone.** No account, no server, no analytics.

<div align="center">
<img src="docs/images/screens.png" alt="The home screen after a scan, the viewer, and the Look settings" width="100%">
</div>

## How it sorts

```mermaid
flowchart LR
  W[Watched folders] --> D[Decode 384×384]
  D --> V[SigLIP 2 vision model<br/>NPU, CPU or GPU]
  V --> H[Small head<br/>+ your examples]
  H --> G{Sure?}
  G -- yes --> S[Stage or move<br/>to a collection]
  G -- no --> R[Sift: you decide]
  R --> H
```

The vision model is [SigLIP 2 SO400M](https://huggingface.co/google/siglip2-so400m-patch14-384) (patch 14, 384 px). It turns each image into a 1152-number embedding. A small classifier head maps the embedding to your classes, and a nearest-neighbour memory of your past answers corrects it. A gate sends low-confidence images, close calls and review classes to Sift.

Measured on a Snapdragon 8 Gen 3 phone:

| Runtime | Time per image | Agreement with full precision (cosine) |
|---|---|---|
| Hexagon NPU, precompiled QNN context | 0.27 s | 0.9994 |
| CPU, FP16 | 5 s | 0.990 |
| Adreno GPU, QNN | 0.6 s | 0.71 (not usable) |

## Install

Kura is not on a store yet. Build it (below), then install the APK:

```sh
adb install -r android/app/build/outputs/apk/release/app-release.apk
```

Then follow [**the setup guide**](docs/GUIDE.md): grant file access, add a model, add your folders.

## Models

The app does not ship a model. You need two files, plus an optional third:

| File | What it is | Where to get it |
|---|---|---|
| `vision_model.onnx` | SigLIP 2 SO400M-384 vision encoder | [onnx-community/siglip2-so400m-patch14-384-ONNX](https://huggingface.co/onnx-community/siglip2-so400m-patch14-384-ONNX) (`vision_model_fp16.onnx`) |
| `sorter_head.onnx` | Your classifier head | Train it with [`training/train_simple.py`](training/train_simple.py) |
| `knn_seeds.bin` | Optional starter examples | Written by the same script |

They go in `Pictures/Kura/models/` on the phone with a `model_manifest.json`. The guide covers [importing a fine-tuned model](docs/GUIDE.md#3-add-a-model) and [training your own head](docs/GUIDE.md#train-your-own-head).

## Building

| Requirements | Command (in `android/`) |
|---|---|
| JDK 21, Android SDK 37 (`local.properties` or `ANDROID_HOME`) | `./gradlew :app:assembleRelease` |

<details>
<summary>Tests and signing</summary>

Unit tests: `./gradlew :app:testDebugUnitTest`.

On-device parity test (CPU vs another backend, on images in `/sdcard/Download`): install both APKs, then
`adb shell am instrument -w -e class com.kura.sorter.ml.BackendParityTest -e other htp com.kura.sorter.test/androidx.test.runner.AndroidJUnitRunner`.

Release builds are signed with the debug key so they install over debug builds. Use your own key before you distribute an APK.

</details>

## Credits

- [SigLIP 2](https://huggingface.co/google/siglip2-so400m-patch14-384) by Google, Apache 2.0.
- [ONNX Runtime](https://onnxruntime.ai/) and the [Qualcomm AI Runtime](https://central.sonatype.com/artifact/com.qualcomm.qti/qnn-runtime) for on-device inference.
- [Coil](https://coil-kt.github.io/coil/) for images, Jetpack Compose and Material 3 Expressive for the UI.
- The artwork in the screenshots belongs to its artists and is shown only to demonstrate sorting.

## License

MIT. See [`LICENSE`](LICENSE).
