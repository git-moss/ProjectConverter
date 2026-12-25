---
title: The ProjectConverter Manual
author: 
- Jürgen Moßgraber
header-includes:
    \usepackage{fancyhdr}
    \pagestyle{fancy}
geometry: margin=2.5cm
papersize: a4paper
date:   \today
...

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

# Welcome to the ProjectConverter Documentation

This tool converts from Cockos Reaper projects to the open DAWproject format and back.

## Installation

[Download][1] and run the matching installer for your operating system.
After that you can start the application ConvertWithMoss.

> **Note**
>
> macOS users should read [README-MACOS.md][2] document for important notices.

## Usage

1. Select a source project file.
2. Select the output folder where you want to create the converted project.
3. The select the source and destination format accordingly. Choosing the same source and destination format is not prevented and might be helpful for checking which information is converted and what is lost.
3. Press the *Convert* button to start the conversion.
   The progress is shown with notification messages in the log area.

## Reaper project as the destination

This destination format has the option to create an arrangement from the Clip Launcher Data. This puts all clips from the Scenes in the DAWproject in the Arranger. Each scene section has the length of the longest clip in the scene. Additionally, range markers are created for each scene using the name of the scene.

## DAWproject as the destination

This destination format has the option to create an arrangement from the Clip Launcher Data similar to the Reaper destination (see above). This might be helpful for DAWs which support the DAWproject format but do not have a Clip Launcher.

The Reaper source has an option to not add audio files to the DAWproject file and keep their original (relative or absolute) file paths.

## Converted data

The following data can currently be converted between the 2 formats.

### Metadata

* Project comment and author field
* Project render metadata
* ID3 tags

###  Transport

* Time-base seconds or beats
* Tempo and signature

### Markers

* Position
* Name
* Color

Range markers are not supported.

### Master Track

* Number of audio channels
* Volume
* Panorama
* Mute
* Solo
* Color

### Tracks

* Folder structure
* Track type - MIDI and audio, AUX if it has receives
* Active state - Reaper has no active state for tracks, instead the track controls are set to locked and all plug-ins of the track are set to offline.
* Number of audio channels
* Volume
* Panorama
* Mute
* Solo
* Color
* Sends
	* Enable
  * Volume
  * Panorama
  * Type (post/pre)
* Devices

### Device

* VST 2, VST 3 and CLAP devices with their state
* Enabled (bypass)
* Loaded (offline)
* Name
* Vendor
* ID
* Role (Instrument, Audio FX)

### Items

* Name
* Position
* Duration
* Fade in, fade out
* Comment
* Loop Start/End

### MIDI Items

* Notes (position, duration, key, velocity, release velocity)
* Envelopes (only from Reaper to DAWproject)
	* Polyphonic / Channel Aftertouch
	* Continuous Controller (CC)
	* Program Change
	* Pitch Bend

### Audio Items

* Type: WAVE or FLAC
* MP4 sources (DAWproject to Reaper)
* The sample
* Playrate

### Video Items

* Video clips from DAWproject to Reaper, including simple warps
* Reaper video items exported as DAWproject audio clips with the audio of the video (MP4 and QuickTime files only)

### Automation

* Master Track
	* Tempo
	* Signature
	* Volume
	* Panorama
* Track
	* volume
	* Panorama
	* Mute
* VST 2 parameter envelopes (both directions)
* VST 3 parameter envelopes (both directions, when parameter IDs are present)

### Known Issues

* No clips in clips in Reaper: nested clips in a DAWproject are tried to be *flattened*, this might cause issues.
* Same for fades which are not on the top level. As a workaround consolidate all clips before export.
* Currently, the following features of the DAWproject format are not supported:
	* Built-in devices.
	* AU plugins.
	* Video from Reaper to DAWproject: only the audio of MP4 and QuickTime files is exported. Video items in other formats or without audio are skipped.
	* Modulation envelope on Panorama on sends.
	* Plug-in automation items, curved envelopes, and disabled envelopes. VST export supports normalized real-valued parameters with linear or hold points. When importing from Reaper, automation point positions are converted to beats; interpolation between points can change across tempo changes, and some DAWs may not correctly import tempo automation. VST 3 export relies on Reaper resolving parameter IDs when the plug-in is available; verify the automation after opening the project, especially if a plug-in or parameter is missing.
	* MIDI parameter envelopes.
	* Complex routings (beyond normal sends).


<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

## Changes

### 1.3 (unreleased)

* New: Improved layout
* New: Added support for MP3 and FLAC
* New: VST 2 and VST 3 parameter automation is converted in both directions (thanks to Stefan Buhrmester).
* New: Video clips are converted from DAWproject to Reaper.
* New: Video items of a Reaper project are converted to audio clips with the audio of the video (MP4 and QuickTime files).
* Fixed: Reaper project as a source without a tempo timeline did crash.
* Fixed: Old Reaper projects without a top level folder structure had missing tracks.
* Fixed: Linear tempo changes from Reaper started one tempo point too late, which moved clips in projects with tempo ramps.
* Fixed: Time units set on lanes and warps of a DAWproject were ignored.
* Fixed: Automation in nested lanes of a DAWproject was ignored.
* Fixed: Media files with an absolute path in a DAWproject were not found.
* Fixed: DAWproject to Reaper: clips in lanes with the time unit seconds were placed at wrong positions (#27).
* Fixed: DAWproject to Reaper: fade lengths in beats were not converted.
* Fixed: DAWproject to Reaper: MIDI clips with a play start were empty or missed notes (#26).  
* Fixed: The conversion did not finish if a looped clip had no length (e.g. missing audio file) or a scene clip had no duration.
* Fixed: Reaper to DAWproject: The length of audio files was cut to full seconds.
* Fixed: DAWproject to Reaper: Looped MIDI clips inside of another clip were not repeated.
* Fixed: DAWproject to Reaper: MIDI clips wrapped in lanes with a play start were shifted twice.
* Fixed: DAWproject to Reaper: Fades and names of clips which contain other clips were lost. The time unit of fades was ignored.
* Fixed: DAWproject to Reaper: Soloed tracks were muted.
* Fixed: Looped items of a Reaper project with a start offset lost notes or audio in the repeated parts.
* Fixed: DAWproject to Reaper: Looped audio clips which are longer than their loop created overlapping items.
* Fixed: Reaper to Reaper: The conversion stopped if an audio file was missing.
* Fixed: Reaper to DAWproject: Tracks without a custom color were orange.
* Fixed: Panorama automation had a wrong range and left/right were swapped.
* Fixed: DAWproject to Reaper: Sends of Cubase projects were 12dB too loud.
* Fixed: The volume automation of sends had a wrong level.
* Fixed: Reaper to DAWproject: VST 2 plug-ins of projects from older Reaper versions were missing.
* Fixed: If a track received several sends all of them got the volume automation of the first one.
* Fixed: Reaper to DAWproject: Notes after muted notes or system exclusive events were too early.
* Fixed: Reaper to DAWproject: The panorama of sends had a wrong range.
* Fixed: Reaper to DAWproject: Projects which close more folders than are open could not be converted.
* Fixed: DAWproject to Reaper: Projects without a transport, without track content types or with dashes in VST 3 IDs could not be converted.
* Fixed: Reaper to DAWproject: The length of items was wrong in projects with tempo changes.
* Fixed: Reaper to DAWproject: Fades shorter than 1 second were lost.
* Fixed: Reaper to DAWproject: The time signature was lost if it was set at the start of the tempo envelope.
* Fixed: The source (or destination) area got wider when clicking on the drop-down list of its path field in a wide window.
* New: DAWproject to Reaper: Tempo and time signature automation is converted, all positions consider tempo changes.
* Fixed: Mute automation was inverted.
* Fixed: DAWproject to Reaper: The play rate of stretched audio clips considers tempo changes.
* Fixed: Reaper to DAWproject: Jumps in the mute automation could be wrong in Bitwig.
* Fixed: Reaper to DAWproject: Linear tempo changes were not recognized by Bitwig.
* Fixed: Reaper to DAWproject: The end marker of MIDI items was converted to a MIDI controller envelope.

### 1.2.14

* Fixed: Clips with negative play-start and negative note positions had the notes at wrong positions.

### 1.2.13

* New: Updated libraries
* Fixed: Clip positions could be wrong if the source dawproject file was stored in seconds.

### 1.2.12

* New: Updated libraries
* Fixed: The app icon was missing

### 1.2.11

* New: Implemented a new logging component. Much faster and does not crash anymore.
* Fixed: Several null pointer issues introduced by Cubase 15.

### 1.2.10

* New: Support enable state (mute) of clips.
* New: Moved markers from Lanes to Arrangement to be compatible with Studio One.
* Fixed: Continue conversion when end notes without start notes are found.


### 1.2.9

* New: Support for FLAC files.
* New: Source project file and destination path stores now the last 20 selections.
* New: Create output folder automatically if it does not exist.
* New: Support for Send parameters enable and panorama.
* DAWproject to Reaper
	* Fixed: DAWproject file with mixed beat and seconds time units might have wrong positions and lengths.
	* Fixed: Several fixes to positioning and offsets for complex wrapped clips.
	* Fixed: Devices were missing on group tracks.
* Reaper to DAWproject
	* New: Support for linear time changes (but does currently not work in any other DAW).

### 1.2.8

* Fixed: (Looped) nested clips could have wrong positions when writing Reaper project.
* Fixed: The playrate could be wrong for non-US locales which do not use a dot when writing Reaper project.
* Fixed: Source time unit in a dawproject file could be falsely detected as beats instead of seconds.

### 1.2.7

* Fixed: Group was missing when it was the 1st track in a group.

### 1.2.6

* Several accessibility improvements and fixes: 
  * Button mnemonics were partially broken.
  * Improved order of tabulator traversal.
  * Added more tooltip info
  * Set default button states, can be execute by pressing *Return*.

### 1.2.5

* New: Huge speed up of media file extraction from DAWproject.
* Fixed: Clips could be missing if a parent wrapper clip had no duration set.

### 1.2.4

* Fixed: Texts in tabs did not show up on Linux.

### 1.2.3

* Fixed: Tempo unit was set to 'linear' but needs to 'bpm'. Bitwig ignores this setting but Studio One does not.

### 1.2.2

* Fixed: New build to fix crash on Macos.

### 1.2.1

* New: Added option on Reaper source to not add audio files to the DAWproject file and keep their original (relative or absolute) file path.
* New: Do not stop DAWproject file creation if an audio file is missing.

### 1.2.0

* New: DAWproject Clip Launcher clips can be converted into the Reaper arranger.
* New: DAWproject Clip Launcher clips can be converted into the DAWproject arranger.
* New: Improved user interface.
* New: Improved layout of manual.
* Fixed: WAV files in 32-bit float and OGG-files had a duration of 0 set in the DAWproject target.
* Fixed: Media files were not added to the destination project when converting DAWproject to DAWproject.

### 1.1.4

* Fixed: Support MIDI clips wrapped in another Lane as exported from Studio One.
* Fixed: File reference converted from Reaper could contain mixed slashes (missing audio in Studio One).
* Fixed: Top level buses are now created as well (Studio One source).

### 1.1.3

* Fixed: A DAWproject which did not confirm to the project XML schema could not be converted but only a warning should have been displayed.
* Fixed: A DAWproject which contained a VST 2 device with an empty (preset) name could not be converted.

### 1.1.2

* New: Only set DAWproject tracks to hybrid if both audio and MIDI is present.
* Fixed: Fixed a crash when a Reaper project contained an empty node.
* Fixed: An error was shown if the last Reaper top track was set as the end of a folder.
* Fixed: Wrong message was logged when presets were about to be saved.

### 1.1.1

* Fixed: Workaround for incorrect color format in Studio One exports.

### 1.1.0

* New: Added more logging and cancellation option when compressing audio files into a DAWproject.
* New: Implemented converting looped audio clips in both directions.
* New: Added support for OGG files when converting from Reaper.
* New: Added conversion of clip comments.
* Fixed: Converting VST3 states from Reaper could crash.

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

[1]: https://mossgrabers.de/Software/ProjectConverter/ProjectConverter.html
[2]: README-MACOS.md
