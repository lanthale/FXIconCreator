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
| macOS | `icon.icns` up to 1024 pixels including Retina; `AppIcon.icon` for Icon Composer; `AppIcon.appiconset` |
| iOS | `AppIcon.appiconset` with light, dark and tinted variants |
| Linux | `hicolor` theme folders from 16 to 512 pixels, scalable and symbolic SVG, templates for the `.desktop` and MetaInfo files |
| Android | launcher icons for all densities |

SVG files are only created from symbols, designs and SVG files, not from PNG images.

## Design with words

Describe your app and the colors you like, in English or German: "weather app in blue with a sun". A small language
model proposes three designs, which you can refine ("darker", "use a guitar") and export like any other icon.

- Everything runs on your computer. Only the model is downloaded once from huggingface.co, after you have agreed.
- The app measures memory and speed and recommends a model. You can choose another one or delete it at any time.

| Model | Download | Recommended from |
|---|---|---|
| Qwen3.5 4B | 2.6 GB | 16 GB memory |
| Qwen3 1.7B | 1.1 GB | 8 GB memory |
| Qwen3.5 0.8B | 0.5 GB | 8 GB memory, if little of it is free or the computer is slow |

The function is optional. On computers that are too weak it is switched off; the rest of the app is not affected.

## Installation notes
- Windows: Execute the installer. If defender is poping up please click on "more info" and then on "run anyway"
- OSX (Apple silicon only, no Intel processors): Goto in the download folder in Finder and right click on the installer file and click "Open". On OSX 11.x open the app and afterwards goto system settings - general tab in the Security & Privacy pane to instruct macOS to ignore its lack of notarization - click on "open anyway". An alternative way is to execute the following cmd on the terminal 'sudo xattr -r -d com.apple.quarantine ~/Applications/FXIconCreator.app'
- Linux: Download the deb package. Run 'sudo dpkg -i fxiconcreator_1.2.0_amd64.deb' and click on the icon or run /opt/fxiconcreator/bin/FXIconCreator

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
| `mvn -f FXIconCreator javafx:run` | starts the app; design with words needs a `mvn package` in the top folder first |

`-Djpackage.type=app-image` skips the installer. An installer can only be built on its own platform; the GitHub workflow
builds all three.

The language model runs in a process of its own (`FXIconAI`) on a small Java runtime inside the package, so that its
memory is freed when you close the function.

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
- LangChain4j https://github.com/langchain4j/langchain4j
- llama.cpp https://github.com/ggml-org/llama.cpp and its Java binding `net.ladenthin:llama`
- OSHI https://github.com/oshi/oshi
- Qwen https://huggingface.co/Qwen (Apache 2.0), converted by Unsloth https://huggingface.co/unsloth
- GraalVM Community Edition https://github.com/oracle/graal (GPL 2 with Classpath Exception). The packages contain its
  Java runtime

## License
FXIconCreator is licensed under the [GNU General Public License, version 3](LICENSE).
