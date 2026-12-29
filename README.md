<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/exiflylogo.webp" width="96" alt="Exifly logo">
  <h1>Exifly</h1>
  <p>See what your photos reveal about you, and share a copy that does not.</p>
  <p>
    <a href="https://github.com/DhruvAthaide/Exifly/releases/latest"><img src="https://img.shields.io/github/v/release/DhruvAthaide/Exifly?label=download&color=1B4AD1" alt="Latest release"></a>
    <img src="https://img.shields.io/badge/Android-7.1%20to%2017-1B4AD1" alt="Android 7.1 to 17">
    <a href="LICENSE"><img src="https://img.shields.io/github/license/DhruvAthaide/Exifly?color=1B4AD1" alt="MIT licence"></a>
  </p>
</div>

Most cameras store the place, the time and the device inside every photo. Anyone who receives the file can read it. Exifly is a free Android app that shows you those details and saves a copy without them. It works offline and has no internet permission.

| Start | What a photo reveals | Every detail | Clean copies |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/start.webp" width="200" alt="Start screen with an example of hidden details being covered"> | <img src="docs/screenshots/found.webp" width="200" alt="Photo list showing location, camera and date for each photo"> | <img src="docs/screenshots/details.webp" width="200" alt="Details of one photo with a button to show the place on a map"> | <img src="docs/screenshots/saved.webp" width="200" alt="The same list after cleaning, with all details blacked out"> |

Exifly follows the dark theme of your phone:

<p align="center">
  <img src="docs/screenshots/found-dark.webp" width="200" alt="Photo list in the dark theme">
  <img src="docs/screenshots/saved-dark.webp" width="200" alt="Clean copies in the dark theme">
</p>

## Download

1. Open the [latest release](https://github.com/DhruvAthaide/Exifly/releases/latest) on your phone and download the APK.
2. Open the file. Android may ask you to allow installs from your browser first.
3. Choose photos in Exifly, or share them to Exifly from your gallery.

You need Android 7.1 or newer.

## What it does

- **Shows what is there.** Location, camera, date and every other readable value. A location can be opened in your map app.
- **Removes all of it.** Camera data (EXIF), editing data (XMP), captions (IPTC), comments, embedded previews and anything appended to the file.
- **Keeps the picture as it was.** JPEG, PNG and WebP are not compressed again, so the pixels stay identical. Rotation and colours are kept.
- **Checks its own work.** Every copy is scanned again before it reaches your gallery. If anything is left, nothing is saved.
- **Asks first.** Nothing is saved until you tap the button, and your originals are never changed.
- **Hides the file name.** Names such as `IMG_20240518_094107` give away the date, so copies get a random name. You can keep the original names instead.
- **Handles many photos at once.** Clean a whole batch and share it in one step.

Clean copies are saved in `Pictures/CleanExif`.

## Supported formats

| Format | Clean copy | Quality |
| --- | --- | --- |
| JPEG, PNG, WebP | Same format | Identical pixels |
| HEIC (Android 9 and newer) | JPEG | Compressed once, at quality 95 |
| AVIF (depends on the phone, usually Android 12 and newer) | JPEG | Compressed once, at quality 95 |

### Good to know

- The video inside a Motion Photo and the brightness layer of an Ultra HDR photo are extra data in the file, so they are removed too.
- Newer Android versions can hide the exact coordinates from apps. Exifly then tells you that a location is stored, without showing where. The clean copy never contains it.
- In animated WebP images, the single frames are copied as they are and not searched for hidden data. All metadata around them is removed.
- Exifly removes data stored in the file. It cannot remove what is visible in the picture, such as a street sign.

## Privacy

Exifly does not request the internet permission, so Android itself stops it from sending anything. There are no accounts, no ads and no tracking. Temporary files stay in the private storage of the app and are deleted after each photo. The app data is excluded from cloud backups.

On Android 9 and older, the app asks for storage access when you save the first copy. Newer versions need no permission at all.

## Build it yourself

You need a recent version of Android Studio with the Android 17 SDK (API 37).

```bash
git clone https://github.com/DhruvAthaide/Exifly.git
```

Open the folder in Android Studio, wait for the Gradle sync and press Run. From the command line, with JDK 17 or newer:

```bash
cd Exifly
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug`. On Windows, use `gradlew.bat`.

### Tests

```bash
./gradlew testDebugUnitTest          # file formats, runs on your computer
./gradlew connectedDebugAndroidTest  # whole process, needs a phone or emulator
./gradlew lintDebug
```

The unit tests also feed thousands of deliberately damaged files to the cleaner. The device tests clean real photos, compare every pixel and check all eight photo orientations.

### How the code is organised

Exifly is written in Java with Android Views and Material 3. All paths are inside `app/src/main/java/com/dhruvathaide/exifly`.

| Path | Responsibility |
| --- | --- |
| `core/MetadataStripper` | Rewrites JPEG, PNG and WebP files. It keeps a short list of parts needed to draw the picture and drops everything else |
| `core/MetadataReader` | Reads the details shown to the user |
| `core/PhotoProcessor` | Runs one photo through import, cleaning, checking and saving |
| `core/GalleryStore` | Saves to the gallery on every supported Android version |
| `ui/` | State, photo list, details sheet and the redaction animation |
| `MainActivity` | Photo picker, shares from other apps and permissions |

## Contributing

Bug reports, ideas and pull requests are welcome.

- **Found a bug?** [Open an issue](https://github.com/DhruvAthaide/Exifly/issues) with your phone model, Android version and the photo format. Please do not attach a photo that contains your own location.
- **Want to change something?** Fork the repository, create a branch and run the tests above before you open a pull request. For larger changes, open an issue first so we can agree on the direction.
- **Looking for a place to start?** Translations, a cleaner for HEIC that keeps the format, and tests on more phones would all help.

Two rules keep the app trustworthy. It must never gain the internet permission, and a photo it cannot fully check must never be shown as clean.

## Licence

Exifly is available under the [MIT licence](LICENSE). The IBM Plex fonts are included under the [SIL Open Font License](licenses/IBM-Plex-OFL.txt).

The photos in the screenshots come from [Unsplash](https://unsplash.com). Their locations, cameras and dates are invented.
