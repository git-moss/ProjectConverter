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
After that you can start the application ProjectConverter.

> **Note**
>
> macOS users should read [README-MACOS.md][2] document for important notices.

## Usage

1. Select a source project file.
2. Select the output folder where you want to create the converted project.
3. Then select the source and destination format accordingly. Choosing the same source and destination format is not prevented and might be helpful for checking which information is converted and what is lost.
3. Press the *Convert* button to start the conversion.
   The progress is shown with notification messages in the log area.

## Reaper project as the destination

This destination format has the option to create an arrangement from the Clip Launcher Data. This puts all clips from the Scenes in the DAWproject in the Arranger. Each scene section has the length of the longest clip in the scene. Additionally, range markers are created for each scene using the name of the scene.

## DAWproject as the destination

This destination format has the option to create an arrangement from the Clip Launcher Data similar to the Reaper destination (see above). This might be helpful for DAWs which support the DAWproject format but do not have a Clip Launcher.

The Reaper source has an option to not add audio files to the DAWproject file and keep their original (relative or absolute) file paths.

## Converted data

The following data can currently be converted between the 2 formats. If something is only converted in one direction, it is noted.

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
* Active state (only from DAWproject to Reaper) - Reaper has no active state for tracks, instead the track controls are set to locked and all plug-ins of the track are set to offline.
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
* Vendor (only from DAWproject to Reaper, in the other direction it is part of the name)
* ID
* Role (Instrument, Audio FX)

### Items

* Name
* Position
* Duration
* Fade in, fade out
* Mute
* Comment
* Loop Start/End - Loops of a DAWproject are converted to individual items in Reaper.

### MIDI Items

* Play rate (only from Reaper to DAWproject)
* Notes (position, duration, key, velocity, release velocity)
* Envelopes (only from Reaper to DAWproject)
	* Polyphonic / Channel Aftertouch
	* Continuous Controller (CC)
	* Program Change
	* Pitch Bend

### Audio Items

* Type: WAVE, FLAC, MP3 or OGG (Vorbis)
* MP4 sources (DAWproject to Reaper)
* The sample
* Play rate, including if the pitch is preserved - Only simple warps with 2 points can be converted to Reaper. If the tempo changes during a stretched item, the average tempo is used.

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
	* Volume of sends
* VST 2 parameter envelopes (both directions)
* VST 3 parameter envelopes (both directions, when parameter IDs are present)

### Known Issues

* No clips in clips in Reaper: nested clips in a DAWproject are tried to be *flattened*, this might cause issues.
* If a clip with fades contains several clips, its fade-in is only applied to the first and its fade-out only to the last item in Reaper. As a workaround consolidate all clips before export.
* Only the active take of a Reaper item is converted.
* Curved envelopes of Reaper are converted to linear ones. Inactive envelopes are not converted, except the tempo envelope.
* Bitwig ignores the setting that the pitch of an audio clip changes with the play rate.
* Bitwig limits the level of sends to 0dB, louder sends of a Reaper project are reduced.
* Currently, the following features of the DAWproject format are not supported:
	* Built-in devices.
	* AU plugins.
	* Video from Reaper to DAWproject: only the audio of MP4 and QuickTime files is exported. Video items in other formats or without audio are skipped.
	* Modulation envelope on Panorama on sends.
	* Plug-in automation items, curved envelopes, and disabled envelopes. VST export supports normalized real-valued parameters with linear or hold points. When importing from Reaper, automation point positions are converted to beats; interpolation between points can change across tempo changes, and some DAWs may not correctly import tempo automation. VST 3 export relies on Reaper resolving parameter IDs when the plug-in is available; verify the automation after opening the project, especially if a plug-in or parameter is missing.
	* MIDI parameter envelopes.
	* Complex routings (beyond normal sends).

## Changes

All changes are listed in the [Changelog](CHANGELOG.md).

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

[1]: https://mossgrabers.de/Software/ProjectConverter/ProjectConverter.html
[2]: README-MACOS.md
