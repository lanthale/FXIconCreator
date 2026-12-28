# FXIconcreator
App to create icon sets (multi resolution) for Linux, Windows, macOS, Android and iOS. An icon starts as

- a PNG image (square, at least 512 x 512, better 1024 x 1024 pixels) or an SVG file,
- one of almost 38,000 symbols from the bundled icon fonts, or
- a description in your own words, see [Design with words](#design-with-words).

Reason for creating such an app was that I had to create app icons out of png files but I was tired to always fire up different virtual machine only to use the native tools to create the icons. All web based icon converter are converting the icons in the wrong format (not as multi resolution).

## What you get

| Platform | Output |
|---|---|
| Windows | `icon.ico` with 14 sizes from 16 to 256 pixels; MSIX assets in all scales and target sizes, plated and unplated for light and dark, with a manifest snippet |
| macOS | `icon.icns` up to 1024 pixels including Retina, with the margin of Apple's icon grid; `AppIcon.icon` for Icon Composer; `AppIcon.appiconset` |
| iOS | `AppIcon.appiconset` with light, dark and tinted variants |
| Linux | `hicolor` theme folders from 16 to 512 pixels, scalable and symbolic SVG, templates for the `.desktop` and MetaInfo files |
| Android | launcher icons for all densities |

SVG files are only created from symbols and SVG files, not from PNG images and drawings.

## Design with words

Describe the icon you have in mind: "an owl reading a book, purple background". The image model FLUX.2 klein draws three
proposals, as an illustration or in a flat style. You can change the one you like ("add glasses, green background"),
have it redrawn in 1024 x 1024 pixels and export it like any other icon. German works too, but the model understands
English better.

You can also say what your app does: "password manager". The app then proposes three motifs, for example "a golden lock with
a shield, purple background". Change them as you like before they are drawn.

- Everything runs on your computer. Only the model (5.1 GB) is downloaded once from huggingface.co, after you have
  agreed. You can delete it at any time.
- A drawing consists of pixels, so there is no SVG version of it.

| Needed | |
|---|---|
| Memory | 8 GB, better 16 GB. The model uses about 4 GB while it draws |
| macOS | Apple silicon with macOS 26 or later |
| Windows | graphics unit with a current driver (Vulkan) |
| Linux | graphics unit with Vulkan, x86-64, glibc 2.38 or later, for example Ubuntu 24.04 |

On an Apple M5 the three proposals take about 35 seconds and the full size about 25 seconds. The function is optional: on other
computers it is switched off, the rest of the app is not affected.

## Installation notes
- Windows: Execute the installer. If defender is poping up please click on "more info" and then on "run anyway"
- OSX (Apple silicon only, no Intel processors): Goto in the download folder in Finder and right click on the installer file and click "Open". On OSX 11.x open the app and afterwards goto system settings - general tab in the Security & Privacy pane to instruct macOS to ignore its lack of notarization - click on "open anyway". An alternative way is to execute the following cmd on the terminal 'sudo xattr -r -d com.apple.quarantine ~/Applications/FXIconCreator.app'
- Linux: Download the deb package. Run 'sudo dpkg -i fxiconcreator_1.4.0_amd64.deb' and click on the icon or run /opt/fxiconcreator/bin/FXIconCreator

## Build the app
The app is compiled to a native binary with GraalVM and packaged with jpackage. You need

- [GraalVM Community Edition for JDK 25](https://github.com/graalvm/graalvm-ce-builds/releases), with `JAVA_HOME` pointing
  to it. Oracle GraalVM also works, but do not publish packages built with it: its license does not fit the GPL
- Maven 3.9 or later
- macOS: Apple silicon and the Xcode command line tools. Windows: Visual Studio with C++ and WiX. Linux:
  `sudo apt install build-essential zlib1g-dev libgtk-3-dev libxtst-dev libgl1-mesa-dev fakeroot`

Run these commands in the top folder:

| Command | Result |
|---|---|
| `mvn clean package -Ppackage` | installer with the native app in `FXIconCreator/target` (dmg, msi or deb) |
| `mvn clean package -Ppackage-jvm` | the same on a normal Java runtime, builds faster |
| `mvn clean package` | compiles and tests only |
| `mvn -f FXIconCreator javafx:run` | starts the app; design with words needs a `mvn package` first |

`-Djpackage.type=app-image` skips the installer. An installer can only be built on its own platform; the GitHub workflow
builds all three.

The pictures are drawn by [stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp). The build downloads
its release for the platform, checks the hash and puts it into the package. The app starts it as a program of its own for
every picture, so that its memory is free again afterwards. To update it, change `sd.release`, `sd.build` and the
profiles `sd-*` in `FXIconCreator/pom.xml`. [llama.cpp](https://github.com/ggml-org/llama.cpp) thinks up the motifs in the
same way, with the text model that belongs to the image model anyway. Its version is `llama.release`, the hashes are in the
same profiles.

The icon of the app is drawn in `FXIconCreator/res/source`: `icon.svg`, `icon-small.svg` for sizes up to 32 pixels and
`AppIcon.icon` for Icon Composer. After a change, export the files in `res/win`, `res/linux`, `res/osx` and
`src/main/resources/img` again. `Assets.car` is made with Xcode 26 or later. `actool` needs absolute paths:

```
cd FXIconCreator && mkdir -p target/icon
xcrun actool "$PWD/res/source/AppIcon.icon" --compile "$PWD/target/icon" --platform macosx \
  --minimum-deployment-target 11.0 --app-icon AppIcon --output-partial-info-plist "$PWD/target/icon/icon.plist"
cp target/icon/Assets.car res/osx/
```

JavaFX and `jfx-static-libs` must have matching versions.

## Credits
All the credit goes to the following open source projects:

- JavaFX https://openjfx.io/
- Ikonli https://github.com/kordamp/ikonli and the authors of the icon fonts. The fonts have licenses of their own;
  please check the one you use, above all for logos and brands
- ControlsFX https://github.com/controlsfx/controlsfx
- StaticFX and Reachability Annotations https://github.com/HebiRobotics
- FXSVGImage https://github.com/hervegirod/fxsvgimage
- icns https://github.com/gino0631/icns
- PNGJ https://github.com/leonbloy/pngj
- Jackson https://github.com/FasterXML/jackson and Apache Commons Text https://commons.apache.org/text
- stable-diffusion.cpp https://github.com/leejet/stable-diffusion.cpp and ggml https://github.com/ggml-org/ggml (MIT)
- llama.cpp https://github.com/ggml-org/llama.cpp (MIT)
- FLUX.2 klein 4B https://huggingface.co/black-forest-labs (Apache 2.0) with the text model Qwen3 4B
  https://huggingface.co/Qwen (Apache 2.0), converted by leejet and Unsloth
- GraalVM Community Edition https://github.com/oracle/graal (GPL 2 with Classpath Exception)

## License
FXIconCreator is licensed under the [GNU General Public License, version 3](LICENSE).
