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

This tool converts projects between Cockos Reaper, the 1010music Bento and the open DAWproject format.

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

The option *Convert ReaEQ, ReaComp, ReaGate and ReaLimit to built-in devices* replaces these plug-ins with the generic equalizer, compressor, noise gate and limiter of the DAWproject format. Enable it if the plug-ins are not available in the destination DAW. The sound is similar but not identical, settings which cannot be converted (e.g. the filters of the detector) are listed in the log. Plug-ins with automated parameters are not replaced. If the option is off, they are exported as VST 2 plug-ins with all of their settings.

The Reaper source has an option to not add audio files to the DAWproject file and keep their original (relative or absolute) file paths.

## 1010music Bento

### Bento project as the source

Select the file *project.xml* in the folder of the project, which is located in the folder *Projects* on the memory card of the Bento. The converted project gets the name of this folder. The samples are searched relative to the root of the memory card. Therefore, select the project directly on the memory card or in a full copy of it.

* The tempo and the name, volume, panorama, mute and solo state of all tracks are converted.
* The notes of all sequences are converted. The pads of one-shot tracks use MIDI channel 10 and start with note 36 (C1) at the lower left pad.
* The loops of loop tracks are converted to audio clips, including volume, panorama and pitch. All loops of a loop group are played at the same time, additional tracks are created for them. If the beat count of a loop is set to *Auto* and the project was saved with an old firmware version, the number of beats is estimated from its length and the tempo of the project.
* Each scene becomes a scene of the Clip Launcher. Additionally, an arrangement is created in which the scenes are played one after the other with their play count and a marker for each scene. Sequences and loops which are not used in a scene are added as additional scenes.
* The sound of all tracks except loop tracks (samples, wavetables, granular), the sends, effects, the swing setting and reversed loops are not converted.

### Bento project as the destination

The created projects require firmware 1.6 or newer.

The project is written to the sub-folder *Projects* of the selected folder. Select the root of the memory card or copy the created folder into the folder *Projects* of the memory card. Do not rename the folder since the project contains its name.

The option *Create Bento Scenes from* selects if the scenes are created from the arrangement or from the scenes of the project.

* The arrangement is split into up to 16 scenes at the markers and additionally after 16 bars. Repetitions are recognized and converted to the play count of the scene. Since each track can only have 8 sequences or loops, parts which return later use the same ones again. The markers are ignored if this allows to convert more of the arrangement.
* Notes are converted to sequences on multi-sample tracks. If a track only contains notes from 36 to 51 on MIDI channel 10 a one-shot track is created. These tracks have no sound: load a patch for each of them on the Bento.
* The audio of a track is combined into 1 loop (WAV, 24 bit) for each scene. This includes the volume and fades of the clips. The loops have a fixed beat count, which means that they follow the tempo of the Bento.
* The volume and mute state of groups is applied to their tracks.
* The Bento supports 8 tracks. A track with notes and audio needs 2 of them.
* Tempo and time signature changes, automation, devices and sends are not converted. The tempo is rounded to full BPM.

## Supported features

The features which are converted for each project format are listed in the [table of supported features][2], separately for reading and writing. Download the file and open it with a spreadsheet application like LibreOffice Calc. The colors mean:

* Green: supported
* Orange: partially supported
* Red: not supported or not possible with this format

Parts of a project which cannot be converted are listed in the log.

## Known Issues

* No clips in clips in Reaper: nested clips in a DAWproject are *flattened*, each visible part of a clip and each pass of a loop is a separate item.
* If a clip with fades contains several clips, its fade-in is only applied to the first and its fade-out only to the last item in Reaper. As a workaround consolidate all clips before export.
* Only the active take of a Reaper item is converted. The effects of an item or take, the take envelopes of MIDI items as well as empty items are not converted.
* The volume and panorama envelopes of Reaper tracks which are applied before the effects (Pre-FX) are not converted.
* Markers of a Reaper project are converted but regions are not.
* The volume of the master track of a Reaper project is limited to 0dB.
* Pre-FX sends of Reaper are converted to pre-fader sends.
* MIDI data can only be stored in items in Reaper: If a MIDI envelope on a track of a DAWproject changes where there is no MIDI item, an additional item with the name 'MIDI Envelopes' is created.
* Curved envelopes of Reaper are converted to several linear segments which follow the curve. Inactive envelopes are not converted, except the tempo envelope.
* Automation items of Reaper are converted to normal automation points, including all repetitions. Automation items which use the built-in LFO are not converted.
* If the tempo changes between 2 automation points, additional points are created to keep the values between them.
* The slope of stretch markers is not converted, the speed between 2 stretch markers is constant. The stretch markers of items which play their audio file repeatedly are not converted.
* Bitwig ignores the setting that the pitch of an audio clip changes with the play rate.
* Bitwig limits the level of sends to 0dB, louder sends of a Reaper project are reduced. Since its sends have no panorama, the panorama automation of sends is ignored as well.
* Currently, the following features of the DAWproject format are not supported:
	* Built-in devices, except the equalizer, compressor, noise gate and limiter: from DAWproject to Reaper they are converted to ReaEQ, ReaComp, ReaGate and ReaLimit without their automation. The other direction is an option of the DAWproject destination. The sound is similar but not identical. Steep low and high pass filters of Bitwig are converted to several bands. Equalizers without an active band are skipped.
	* AU plugins.
	* Video from Reaper to DAWproject: only the audio of MP4 and QuickTime files is exported. Video items in other formats or without audio are skipped.
	* Disabled envelopes of plug-ins. VST export supports normalized real-valued parameters with linear or hold points. Some DAWs may not correctly import tempo automation. VST 3 export relies on Reaper resolving parameter IDs when the plug-in is available; verify the automation after opening the project, especially if a plug-in or parameter is missing.
	* Mute automation of the master track.
	* VCA channels, they are converted to normal tracks. Sends and clips of the master track.
	* Timbre and formant expressions of clips and notes. Gain, panorama and transpose expressions of notes.
	* Complex routings (beyond normal sends and the output of a track).

<div style="page-break-after: always; visibility: hidden"> 
\pagebreak 
</div>

[1]: https://mossgrabers.de/Software/ProjectConverter/ProjectConverter.html
[2]: https://github.com/git-moss/ProjectConverter/blob/main/documentation/SupportedFeaturesProjectFormats.fods
