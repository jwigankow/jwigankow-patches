# Sync Foldable Patches

Morphe patches adding foldable display enhancements to Sync for Reddit.

## ❓ About

Adds a **Columns (unfolded)** option to the **Cards** view type settings in Sync for Reddit. The option is only shown on foldable devices (detected via the hinge angle sensor) and applies in portrait orientation only.

### How to use these patches

Click the button below, or manually add this repo url to Morphe Manager: https://github.com/jwigankow/sync-foldable

<a href="https://morphe.software/add-source?github=jwigankow/sync-foldable">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

## 🩹 Patches list

<!-- PATCHES_START -->
> **[v1.0.0](https://github.com/jwigankow/sync-foldable/releases/tag/v1.0.0)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**1 patch** across **1 app**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Sync**](PATCHES.md#sync-comlaurencedawsonreddit_sync) | 1 | `v23.06.30-13:39` | [`com.laurencedawson.reddit_sync`](https://play.google.com/store/apps/details?id=com.laurencedawson.reddit_sync) |
<!-- PATCHES_END -->

### 🛠️ Building locally

- Run `./gradlew buildAndroid`
- The built patches .mpp file is found in `patches/build/libs/patches-*.mpp`
- Patch the mpp file using [Morphe-Desktop](https://github.com/MorpheApp/morphe-desktop)
  like any other patch bundle.

See the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation) for more information.

## 📜 License

Sync Foldable Patches are licensed under the [GNU General Public License v3.0](LICENSE)
