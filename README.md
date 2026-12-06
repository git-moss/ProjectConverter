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
* The sample
* Playrate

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

### Known Issues

* No clips in clips in Reaper: nested clips in a DAWproject are tried to be *flattened*, this might cause issues.
* Same for fades which are not on the top level. As a workaround consolidate all clips before export.
* Currently, the following features of the DAWproject format are not supported:
	* Built-in devices.
	* AU plugins.
	* Video clips.
	* Modulation envelope on Panorama on sends.
	* VST parameter envelopes.
	* MIDI parameter envelopes.
	* Complex routings (beyond normal sends).
	* Continuous tempo changes.


<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

## Changes

### 1.3 (unreleased)

* New: Improved layout
* New: Added support for MP3 and FLAC
* Fixed: Reaper project as a source without a tempo timeline did crash.
* Fixed: Old Reaper projects without a top level folder structure had missing tracks.  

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

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

# JaySeesea Fork

This fork extends the original ProjectConverter with a new source format (Ableton Live) and goes considerably further on the Reaper destination: automation envelopes, MIDI controller/expression envelopes, built-in device conversion with a Reaper equivalent, and a detailed conversion report written into the Reaper project notes.

## New: Ableton Live (.als) source format

* Reads an Ableton Live Set (gzip-compressed XML), both the Arrangement and the Session (Clip Launcher) view.
* Tracks: MIDI, audio, group ("folder") tracks and return tracks, with volume, panorama, track activator (mute) and sends (pre/post, including panorama and enable).
* Clips: MIDI notes, audio clips (warped and unwarped, loops, fades, play start), scenes converted to DAWproject scenes.
* Devices: VST2 and VST3 plug-ins are converted with their full state (the plug-in chunk/preset is extracted from the Live Set and written as an FXP/VST3 preset).
* Native Live devices (EQ Eight, FilterEQ3, Compressor, Glue Compressor, Gate, Limiter, Utility, Delay, Simple Delay, Chorus, Saturator) are mapped to an equivalent built-in DAWproject device or a generic JSFX device descriptor with their settings, see "Built-in device conversion" below.
* Devices and racks without a conversion path (instruments, parallel-chain racks, Max for Live devices) are not converted but are fully listed, with every parameter value, in a companion report file `<project name> - Ableton Live devices.txt` written next to the output project, and in the Reaper project notes (see below).
* Automation: volume, panorama, track activator, sends, tempo, time signature and device/plug-in parameters.

## Built-in device conversion (DAWproject → Reaper)

* The DAWproject built-in devices `Equalizer`, `Compressor`, `NoiseGate` and `Limiter` are converted to real Reaper effects with their settings instead of being skipped:
  * `Equalizer` → ReaEQ (all bands, type, frequency, gain, Q, bypass; steep 48 dB/oct filters are emulated with several ReaEQ bands).
  * `Compressor`, `NoiseGate`, `Limiter` → the matching stock JSFX effect shipped with Reaper (Major Tom Compressor, Downward Expander, Event Horizon Limiter), with threshold, ratio, attack, release, gain, etc. carried over.
* A generic JSFX built-in device (used by the Ableton Live conversion for Utility, Delay, Chorus, Saturator, ...) is written as a real JSFX effect with its slider values.
* A built-in device for which the source project exports no settings at all (this is how Bitwig Studio exports its native devices other than Compressor in `.dawproject`) is still inserted at its original position in the FX chain, as the closest equivalent stock JSFX effect, with default values and **bypassed**, so the audio is unaffected until it is adjusted by hand.
* Every one of these replacements, and every native/built-in device that has no Reaper equivalent at all, is listed with its original settings in the Reaper project notes.

## Reaper project notes as a conversion report

* `File > Project settings > Notes` of the generated Reaper project now contains, in addition to the original project comment:
  * A per-track, per-device report of how each effect was converted: kept with its full state, replaced by an equivalent Reaper effect (with the converted settings), replaced by a bypassed default-value placeholder, or not converted at all.
  * For built-in/native devices, every original parameter value (in readable units: dB, Hz, ms, Q, ...).
  * The full content of any companion report produced by the source format (e.g. the Ableton Live devices report) is appended as well, so a single file documents the whole conversion.

## Automation envelopes (DAWproject → Reaper), extended

* Previously only Track/Master volume and panorama were converted. Now also converted:
  * Track and Master mute, send volume, send panorama and send enable (as mute).
  * Bypass and parameter automation of VST/CLAP devices, inserted at the right position behind the device in the FX chain.
  * Tempo and time signature automation, combined into Reaper's tempo envelope.
  * The interpolation (linear/hold) of each automation segment is now preserved instead of always being linear.
* MIDI controller-style envelopes (continuous controller/CC, pitch-bend, poly/channel aftertouch, program change), both at the track/arrangement level and inside a MIDI clip's own lanes, are converted into Reaper's MIDI CC lane events, including their loop/offset handling inside looped clips, instead of being silently dropped.
* Audio clip expressions (gain, panorama, transpose) are converted to the Reaper media item's volume/pan and playback pitch (constant values only; a clear notification is logged if the source used a varying value).

## Other fixes and improvements in this fork

* Reaper destination: the sample offset of a warped/time-stretched audio clip is now scaled by its play rate, and looped audio items now restart each repetition at the loop start instead of at the clip's play start — both were silently wrong before.
* VST2 preset names read back from a `.fxp` file are correctly truncated at the first null character instead of keeping the zero-padding.
* Reaper source: the time base of FX parameter envelopes is converted like any other envelope, instead of being passed through as raw seconds regardless of the project tempo.
* Reaper source: devices without an index (bypass, "wet", "delta") no longer corrupt the parameter ID parsing of the following, real device parameter. 
