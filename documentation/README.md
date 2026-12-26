---
title: The ProjectConverter Manual
author: 
- Jürgen Moßgraber
header-includes:
    - \usepackage{fancyhdr}
    - \pagestyle{fancy}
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
> macOS users should read the chapter *Notes for macOS* for important notices.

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

The following data can currently be converted between the 2 formats. If something is only converted in one direction, it is noted. Parts of a project which cannot be converted are listed in the log.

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
* Output - An output to another track is a send in Reaper while the routing to the parent is switched off. If the level of the send is not 0dB, it is moved to the volume of the track and its other sends.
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

* Play rate, volume and pitch (only from Reaper to DAWproject) - The volume is applied to the velocity and the pitch to the key of the notes.
* Notes (position, duration, key, velocity, release velocity)
* Envelopes - They can be stored in the clips or on the track of a DAWproject. Linear changes are converted to several MIDI events. The pressure of single notes is converted to polyphonic aftertouch.
	* Polyphonic / Channel Aftertouch
	* Continuous Controller (CC)
	* Program Change
	* Pitch Bend

### Audio Items

* Type: WAVE, FLAC, MP3 or OGG (Vorbis)
* MP4 sources (DAWproject to Reaper)
* The sample
* Volume, panorama and pitch, including changes inside of a clip or item (gain, panorama and transpose expressions, volume, panorama and pitch envelopes of a take)
* Mute envelope of a take (Reaper to DAWproject only, converted to volume changes)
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
* CLAP parameter envelopes (only from Reaper to DAWproject)

### Known Issues

* No clips in clips in Reaper: nested clips in a DAWproject are *flattened*, each visible part of a clip and each pass of a loop is a separate item.
* If a clip with fades contains several clips, its fade-in is only applied to the first and its fade-out only to the last item in Reaper. As a workaround consolidate all clips before export.
* Only the active take of a Reaper item is converted. The stretch markers and effects of an item or take, the take envelopes of MIDI items as well as empty items are not converted.
* The volume and panorama envelopes of Reaper tracks which are applied before the effects (Pre-FX) are not converted.
* Markers of a Reaper project are converted but regions are not.
* The volume of the master track of a Reaper project is limited to 0dB.
* Pre-FX sends of Reaper are converted to pre-fader sends.
* MIDI data can only be stored in items in Reaper: MIDI envelopes on a track of a DAWproject are only converted where there is a MIDI item.
* Curved envelopes of Reaper are converted to linear ones. Inactive envelopes are not converted, except the tempo envelope.
* Positions of automation points are converted from seconds to beats. If the tempo changes between 2 points, the values between them can differ slightly.
* Bitwig ignores the setting that the pitch of an audio clip changes with the play rate.
* Bitwig limits the level of sends to 0dB, louder sends of a Reaper project are reduced.
* Currently, the following features of the DAWproject format are not supported:
	* Built-in devices.
	* AU plugins.
	* Video from Reaper to DAWproject: only the audio of MP4 and QuickTime files is exported. Video items in other formats or without audio are skipped.
	* Modulation envelope on Panorama on sends.
	* Plug-in automation items, curved envelopes, and disabled envelopes. VST export supports normalized real-valued parameters with linear or hold points. Some DAWs may not correctly import tempo automation. VST 3 export relies on Reaper resolving parameter IDs when the plug-in is available; verify the automation after opening the project, especially if a plug-in or parameter is missing.
	* Mute automation of the master track.
	* Timbre and formant expressions of clips and notes. Gain, panorama and transpose expressions of notes.
	* Complex routings (beyond normal sends and the output of a track).

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

[1]: https://mossgrabers.de/Software/ProjectConverter/ProjectConverter.html
