# Kura setup guide

This guide takes you from a fresh install to a phone that sorts its own downloads. It takes about ten minutes, most of it downloading the model.

## 1. Install and grant access

1. Install the APK (see the [README](../README.md#install)).
2. Open Kura, then **Settings** (the sliders icon at the top right) > **System Health & Models**.
3. Tap **All Files Access** and allow it. Kura needs it to read your download folders and move files into its collections.
4. Tap **Unrestricted Battery** and allow it, so background sorting is not killed. Some phone makers have an extra battery setting for each app; set Kura to unrestricted there too.

## 2. Add your folders

Kura watches **Download** from the start. To add more, open **Activity** (the clock icon), tap **Add inbox** and pick a folder, for example the one your browser, Discord or art app saves into.

Collections live in `Pictures/Kura/<collection name>/`. Kura never watches its own folders.

## 3. Add a model

Kura needs a vision model and a classifier head in `Pictures/Kura/models/`:

```text
Pictures/Kura/models/
├── model_manifest.json   which files to load and which classes the head knows
├── vision_model.onnx     SigLIP 2 SO400M-384 vision encoder
├── sorter_head.onnx      your classifier head
└── knn_seeds.bin         optional starter examples
```

### The vision model

Download `onnx/vision_model_fp16.onnx` (857 MB) from [onnx-community/siglip2-so400m-patch14-384-ONNX](https://huggingface.co/onnx-community/siglip2-so400m-patch14-384-ONNX/tree/main/onnx) and rename it to `vision_model.onnx`.

### The head

Train one on your own images in a few minutes, as described in [Train your own head](#train-your-own-head) below. The script writes `sorter_head.onnx`, `knn_seeds.bin` and `model_manifest.json`.

### Copy the files to the phone

Either way works:

- **From a PC:** `adb push vision_model.onnx sorter_head.onnx knn_seeds.bin model_manifest.json /sdcard/Pictures/Kura/models/`
- **On the phone:** Settings > **Import Model**, once for each file. Kura names imports by their file name: a file with `vision` in its name becomes `vision_model.onnx`, one with `head` becomes `sorter_head.onnx`, a `.json` becomes the manifest, and a `.bin` becomes the seeds.

Settings shows **Model ready** when it finds both models. Kura reads the folder each time it scans, so you can swap files without reinstalling.

### Using a fine-tuned vision model

Any ONNX vision encoder works if it meets this contract:

| | Requirement |
|---|---|
| Input | one float tensor `[1, 3, S, S]`, RGB, values scaled to [-1, 1] (`pixel / 127.5 - 1`), the image stretched to S×S |
| Output | an embedding of shape `[1, D]`. Kura uses the first rank-2 output, so extra outputs such as `last_hidden_state` are fine |
| Manifest | `image_size` = S, `embedding_dim` = D |

When you change the vision model, train a new head on its embeddings: a head only works with the encoder it was trained on. After a model change, Kura re-sorts the staged images you have not answered yet.

### Faster: the NPU (Snapdragon phones)

The CPU path takes about 5 s per image. On Snapdragon 8 Gen 2 and newer, the Hexagon NPU takes about 0.3 s, but it needs a context compiled ahead of time for your chip:

1. Make a free account on [Qualcomm AI Hub](https://aihub.qualcomm.com/) and install `qai-hub`.
2. Compile the FP32 vision model for your phone's chip with `--target_runtime precompiled_qnn_onnx --compute_unit npu --quantize_full_type float16`. [`training/aihub_eval.py`](../training/aihub_eval.py) does this, then profiles and scores the result against the FP32 model.
3. Download the compiled model. It is a small `.onnx` wrapper and a large `.bin`. Rename them to `vision_model_htp.onnx` and `vision_model_htp.bin`, and edit the `ep_cache_context` attribute inside the `.onnx` to point to `./vision_model_htp.bin`.
4. Copy both to `Pictures/Kura/models/` and set `"backend": "htp"` in the manifest.

If the context fails to load, Kura falls back to the CPU and says so in Settings. The GPU backend (`"backend": "gpu"`) runs but loses too much precision on Adreno to be useful.

## 4. Sort

Tap **Scan**. The bar at the bottom fills as Kura works. It slows down or pauses when the phone gets warm; you can change the temperatures in Settings.

- **Dry run** (the default): Kura only stages its choices. Approve them from Activity. Everything can be undone.
- **Live:** Kura moves files as it goes. Switch in Activity.
- **Sift:** the images Kura is unsure of. Flick right to accept its guess, left for its second guess, up to skip, or tap a collection. Every answer teaches the on-device memory.
- **New collections:** tap **+ New** on the home screen. To have the model sort into it, train the head with a class folder of the same name (lowercase, spaces become `_`).

## 5. The Private collection

**Private** is locked: opening it needs your fingerprint or PIN, its thumbnails are blurred elsewhere in the app, and a `.nomedia` file hides it from other gallery apps. Images the head thinks might belong there go to Sift even when another class wins (the sensitive guard in Settings sets how cautious this is). To train the head for it, pass `--private-class <folder>` to the training script.

---

## Train your own head

You need Python 3.10 or newer, the vision model, and a few dozen images per class (more is better; 100+ per class works well).

1. Put your images in one folder per class:

   ```text
   data/
   ├── wallpapers/
   ├── artworks/
   ├── memes/
   └── screenshots/
   ```

   `wallpapers` and `artworks` match Kura's built-in collections. Any other name becomes a new collection.

2. Install the requirements and train:

   ```sh
   pip install -r training/requirements.txt
   python training/train_simple.py --data data --vision vision_model.onnx --out out --review-classes memes,screenshots
   ```

   `--review-classes` lists classes that should always ask you first. Add `--cuda` if you have an NVIDIA GPU and `onnxruntime-gpu`. Embeddings are cached in `out/`, so a second run only embeds new images.

3. Copy `out/sorter_head.onnx`, `out/knn_seeds.bin` and `out/model_manifest.json` to the phone, next to `vision_model.onnx`.

The script fits a logistic-regression head on the 1152-number embeddings plus the image's aspect ratio and resolution, calibrates its confidence, and saves up to 150 examples per class as starter memory. Your answers in Sift then add to that memory on the phone.

For bigger changes, such as fine-tuning SigLIP 2 itself, train in PyTorch, export the vision tower to ONNX with the contract above, and retrain the head on the new embeddings.
