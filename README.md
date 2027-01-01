# jwigankow Patches

Personal collection of patches for Android apps, built for use with Morphe.

## ❓ About

A collection of custom patches for Android apps (including Sync for Reddit), built for use with Morphe.

### How to use these patches

Click the button below, or manually add this repo url to Morphe Manager: https://github.com/jwigankow/jwigankow-patches

<a href="https://morphe.software/add-source?github=jwigankow/jwigankow-patches">
  <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

## 🩹 Patches list

<!-- PATCHES_START -->
> **[v1.3.1](https://github.com/jwigankow/jwigankow-patches/releases/tag/v1.3.1)**&nbsp;&nbsp;&middot;&nbsp;&nbsp;`main`&nbsp;&nbsp;&middot;&nbsp;&nbsp;**12 patches** across **2 apps**&nbsp;&nbsp;&middot;&nbsp;&nbsp;[Full details](PATCHES.md)

| # | App | Patches | Version | Package |
|---|---|---|---|---|
| 1 | [**Creators' App**](PATCHES.md#creators-app-jpcosonyipsportalapp) | 2 | `3.6.2` | [`jp.co.sony.ips.portalapp`](https://play.google.com/store/apps/details?id=jp.co.sony.ips.portalapp) |
| 2 | [**Sync**](PATCHES.md#sync-comlaurencedawsonreddit_sync) | 10 | `v23.06.30-13:39` | [`com.laurencedawson.reddit_sync`](https://play.google.com/store/apps/details?id=com.laurencedawson.reddit_sync) |
<!-- PATCHES_END -->

### 🛠️ Building locally

- Run `./gradlew buildAndroid`
- The built patches .mpp file is found in `patches/build/libs/patches-*.mpp`
- Patch the mpp file using [Morphe-Desktop](https://github.com/MorpheApp/morphe-desktop)
  like any other patch bundle.

See the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation) for more information.

## 📜 License

jwigankow Patches are licensed under the [GNU General Public License v3.0](LICENSE)
