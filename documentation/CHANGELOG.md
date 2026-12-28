# Changes

## 1.3 (unreleased)

* New: Improved layout.
* New: Parts of a project which cannot be converted are now listed in the log (e.g. built-in devices, AU and JS plug-ins, takes, regions, effects of items).
* New: Added support for 1010music Bento projects as a source and as a destination (see the documentation).
* Fixed: The source (or destination) area got wider when clicking on the drop-down list of its path field in a wide window.
* Fixed: The Reaper tab was not selected if the file ending was in upper case (.RPP).
* Fixed: The source format was not changed if a project was selected from the drop-down list.
* Fixed: The author was repeated and the line breaks of the project notes were lost if a project was converted to the other format and back.
* Fixed: Names which contain quotes or apostrophes were cut off or written wrongly.
* Fixed: Different audio files with the same name overwrote each other.
* Fixed: DAWproject to DAWproject: The routing could be wrong if a Reaper project was converted before.
* Fixed: If the conversion was stopped by an unexpected error, the log still ended with 'Done'.
* Fixed: Messages about unsupported envelopes were followed by an empty row in the log.
* Fixed: The conversion did not finish if a looped clip had no length (e.g. missing audio file) or a scene clip had no duration.
* Fixed: DAWproject to Reaper: Projects without a transport, without track content types or with dashes in VST 3 IDs could not be converted.
* Fixed: Reaper to DAWproject: The time unit of markers was missing and their positions were wrong in Bitwig in projects with tempo changes.
* Fixed: Reaper to DAWproject: Some markers were missing.
* Fixed: DAWproject to Reaper: Markers without a name lost their color or were converted to regions.
* Tempo and time signature
  * New: DAWproject to Reaper: Tempo and time signature automation is converted, all positions consider tempo changes.
  * Fixed: DAWproject to Reaper: Markers, tempo and time signature automation were lost if the arrangement has no lanes.
  * Fixed: Reaper project as a source without a tempo timeline crashed.
  * Fixed: Reaper projects without a tempo setting could not be converted.
  * Fixed: Linear tempo changes from Reaper started one tempo point too late, which moved clips in projects with tempo ramps.
  * Fixed: Reaper to DAWproject: The length of items was wrong in projects with tempo changes.
  * Fixed: Reaper to DAWproject: The time signature was lost if it was set at the start of the tempo envelope.
  * Fixed: Reaper to DAWproject: Linear tempo changes were not recognized by Bitwig.
* Tracks and mixer
  * New: DAWproject to Reaper: VCA channels, sends and clips of the master track as well as lost settings of groups are logged.
  * New: The output of tracks is converted if it is not the parent folder or the master (e.g. a bus).
  * Fixed: Old Reaper projects without a top level folder structure had missing tracks.
  * Fixed: Reaper to DAWproject: Projects which close more folders than are open could not be converted.
  * Fixed: DAWproject to Reaper: Soloed tracks were muted.
  * Fixed: Reaper to DAWproject: Tracks without a custom color were orange.
  * Fixed: The level of sends was wrong by 12dB.
  * Fixed: Reaper to DAWproject: The panorama of sends had a wrong range.
  * Fixed: Reaper to DAWproject: Tracks which use sends instead of the routing to their parent folder or the master were too loud.
  * Fixed: DAWproject to Reaper: Tracks after an empty group were moved out of their parent group.
  * Fixed: DAWproject to Reaper: Sends to group tracks were lost.
  * Fixed: DAWproject to Reaper: Pre-fader sends were converted to pre-FX ones.
  * Fixed: DAWproject to Reaper: The volume was lost if a track had no panorama and vice versa.
  * Fixed: DAWproject to Reaper: Volumes and volume automation in decibel were converted to wrong values.
  * Fixed: DAWproject to Reaper: Panorama values with a linear unit were converted to wrong values.
* Items and clips
  * New: The color of items is converted.
  * New: DAWproject to Reaper: Linked clips are converted.
  * New: DAWproject to Reaper: The number of clips which are exported without any content (e.g. by Cubase) is logged.
  * New: Reaper to DAWproject: The active take of an item is converted instead of the first one.
  * New: The color of scenes is converted when creating an arrangement from the Clip Launcher Data.
  * Fixed: Scenes which contain only one clip slot without lanes were lost when creating an arrangement from the Clip Launcher Data.
  * Fixed: Scenes in which no clip has a duration were lost when creating an arrangement from the Clip Launcher Data.
  * Fixed: DAWproject to Reaper: The play stop of a clip was ignored if the clip is longer.
  * Fixed: DAWproject to Reaper: All clips of a track without a mixer channel were lost.
  * Fixed: Time units set on lanes and warps of a DAWproject were ignored.
  * Fixed: DAWproject to Reaper: clips in lanes with the time unit seconds were placed at wrong positions (#27).
  * Fixed: DAWproject to Reaper: fade lengths in beats were not converted.
  * Fixed: DAWproject to Reaper: Crossfades were not converted.
  * Fixed: DAWproject to Reaper: The loop, start offset and mute state of a clip were ignored if it contained clips which contain other clips.
  * Fixed: DAWproject to Reaper: Empty items were created for clips which start or end exactly at the border of their parent clip.
  * Fixed: DAWproject to Reaper: Fades and names of clips which contain other clips were lost. The time unit of fades was ignored.
  * Fixed: Reaper to DAWproject: Fades shorter than 1 second were lost.
  * Fixed: Looped items of a Reaper project with a start offset lost notes or audio in the repeated parts.
  * Fixed: DAWproject to Reaper: Comments of clips were lost if the clip did not contain other clips.
* MIDI items
  * New: DAWproject to Reaper: Continuous controllers, pitch bend, aftertouch and program changes are converted. The pressure of notes is converted to polyphonic aftertouch.
  * New: DAWproject to Reaper: MIDI envelopes on a track are also converted where there is no MIDI item. Additional items are created for them.
  * New: Reaper to DAWproject: The volume and pitch of MIDI items is applied to the velocity and key of the notes.
  * Fixed: Reaper to DAWproject: The values of continuous controllers, pitch bend, aftertouch and program changes had a wrong range.
  * Fixed: DAWproject to Reaper: MIDI clips with a play start were empty or missed notes (#26).
  * Fixed: DAWproject to Reaper: Directly following notes with the same key could be wrong if the notes were not sorted by time.
  * Fixed: DAWproject to Reaper: Looped MIDI clips inside of another clip were not repeated.
  * Fixed: DAWproject to Reaper: MIDI clips wrapped in lanes with a play start were shifted twice.
  * Fixed: Reaper to DAWproject: Notes after muted notes or system exclusive events were too early.
  * Fixed: Reaper to DAWproject: The end marker of MIDI items was converted to a MIDI controller envelope.
  * Fixed: DAWproject to Reaper: Note positions and velocities could be slightly too low. Notes without a velocity were silent.
* Audio and video items
  * New: The volume, panorama and pitch of audio items is converted.
  * New: Stretch markers are converted in both directions. DAWproject to Reaper: Audio clips with more than 2 warp points were played with their original speed.
  * New: The volume, panorama and pitch envelopes of the takes of audio items are converted.
  * New: Reaper to DAWproject: The mute envelope of the takes of audio items is converted to volume changes.
  * New: Added support for MP3, OGG and FLAC.
  * New: Reaper to DAWproject: The play rate of items is converted.
  * New: Video clips are converted from DAWproject to Reaper.
  * New: Video items of a Reaper project are converted to audio clips with the audio of the video (MP4 and QuickTime files).
  * New: DAWproject to Reaper: Warps which contain anything else than audio or video are logged.
  * Fixed: Media files with an absolute path in a DAWproject were not found.
  * Fixed: Reaper to DAWproject: The length of audio files was cut to full seconds.
  * Fixed: DAWproject to Reaper: Looped audio clips which are longer than their loop created overlapping items.
  * Fixed: DAWproject to Reaper: The loop of audio clips was ignored if it was not set on a parent clip.
  * Fixed: Reaper to Reaper: The conversion stopped if an audio file was missing.
  * Fixed: DAWproject to Reaper: The play rate of stretched audio clips considers tempo changes.
  * Fixed: DAWproject to Reaper: The play rate of stretched audio clips was wrong if the tempo changes after the end of the clip but before the end of its audio file.
  * Fixed: DAWproject to Reaper: Stretched clips with an offset started at the wrong position.
  * Fixed: Reaper to DAWproject: An audio file with an unknown format does not stop the conversion anymore.
* Automation
  * New: Reaper to DAWproject: Automation items of track, send and plug-in envelopes are converted to normal automation points. Those which use the built-in LFO are listed in the log.
  * New: The panorama automation of sends is converted.
  * New: The automation of the enabled state (mute) of sends is converted.
  * New: Reaper to DAWproject: Curved envelopes (slow start/end, fast start, fast end and Bezier) are converted to several linear segments which follow the curve.
  * Fixed: Automation in nested lanes of a DAWproject was ignored.
  * Fixed: Panorama automation had a wrong range and left/right were swapped.
  * Fixed: Mute automation was inverted.
  * Fixed: The volume automation of sends had a wrong level.
  * Fixed: If a track received several sends all of them got the volume automation of the first one.
  * Fixed: Hold points in volume, panorama and send automation were converted to linear ones.
  * Fixed: DAWproject to Reaper: The volume between 2 automation points differed from the source.
  * Fixed: Automated volume, panorama and mute of tracks and sends were wrong if the fader, knob or mute button was not in its neutral position.
  * Fixed: Reaper to DAWproject: The positions of automation points (incl. tempo and time signature) were wrong in Bitwig in projects with tempo changes.
  * Fixed: The values between 2 automation points were wrong if the tempo changes between them.
  * Fixed: Reaper to DAWproject: Inactive track envelopes are no longer converted.
  * Fixed: Reaper to DAWproject: Jumps in the mute automation could be wrong in Bitwig.
  * Fixed: Reaper to DAWproject: Automation ramps which end in a hold point were not recognized by Bitwig.
* Plug-ins
  * New: VST 2 and VST 3 parameter automation is converted in both directions (thanks to Stefan Buhrmester).
  * New: Reaper to DAWproject: CLAP parameter automation is converted.
  * New: DAWproject to Reaper: Built-in equalizers, compressors, noise gates and limiters are converted to ReaEQ, ReaComp, ReaGate and ReaLimit.
  * New: Added an option to the DAWproject destination to convert ReaEQ, ReaComp, ReaGate and ReaLimit to built-in devices.
  * Fixed: The state of VST 2 plug-ins which only store the values of their parameters was written with a wrong byte order to the DAWproject and could not be read correctly from DAWprojects of other applications.
  * Fixed: DAWproject to Reaper: The size of the state was wrong for VST 2 plug-ins which only store the values of their parameters.
  * Fixed: The state of CLAP plug-ins was not converted correctly. Bitwig could not find the plug-ins of converted Reaper projects.
  * Fixed: Reaper to DAWproject: VST 2 plug-ins of projects from older Reaper versions were missing.
  * Fixed: DAWproject to Reaper: The names of VST 2 presets contained additional characters.
  * Fixed: A plug-in with an invalid ID or a corrupted state does not stop the conversion anymore.
  * Fixed: DAWproject to Reaper: VST 2 plug-ins with an ID above 2147483647 could not be converted.

## 1.2.14

* Fixed: Clips with negative play-start and negative note positions had the notes at wrong positions.

## 1.2.13

* New: Updated libraries
* Fixed: Clip positions could be wrong if the source dawproject file was stored in seconds.

## 1.2.12

* New: Updated libraries
* Fixed: The app icon was missing

## 1.2.11

* New: Implemented a new logging component. Much faster and does not crash anymore.
* Fixed: Several null pointer issues introduced by Cubase 15.

## 1.2.10

* New: Support enable state (mute) of clips.
* New: Moved markers from Lanes to Arrangement to be compatible with Studio One.
* Fixed: Continue conversion when end notes without start notes are found.

## 1.2.9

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

## 1.2.8

* Fixed: (Looped) nested clips could have wrong positions when writing Reaper project.
* Fixed: The playrate could be wrong for non-US locales which do not use a dot when writing Reaper project.
* Fixed: Source time unit in a dawproject file could be falsely detected as beats instead of seconds.

## 1.2.7

* Fixed: Group was missing when it was the 1st track in a group.

## 1.2.6

* Several accessibility improvements and fixes: 
  * Button mnemonics were partially broken.
  * Improved order of tabulator traversal.
  * Added more tooltip info
  * Set default button states, can be execute by pressing *Return*.

## 1.2.5

* New: Huge speed up of media file extraction from DAWproject.
* Fixed: Clips could be missing if a parent wrapper clip had no duration set.

## 1.2.4

* Fixed: Texts in tabs did not show up on Linux.

## 1.2.3

* Fixed: Tempo unit was set to 'linear' but needs to 'bpm'. Bitwig ignores this setting but Studio One does not.

## 1.2.2

* Fixed: New build to fix crash on Macos.

## 1.2.1

* New: Added option on Reaper source to not add audio files to the DAWproject file and keep their original (relative or absolute) file path.
* New: Do not stop DAWproject file creation if an audio file is missing.

## 1.2.0

* New: DAWproject Clip Launcher clips can be converted into the Reaper arranger.
* New: DAWproject Clip Launcher clips can be converted into the DAWproject arranger.
* New: Improved user interface.
* New: Improved layout of manual.
* Fixed: WAV files in 32-bit float and OGG-files had a duration of 0 set in the DAWproject target.
* Fixed: Media files were not added to the destination project when converting DAWproject to DAWproject.

## 1.1.4

* Fixed: Support MIDI clips wrapped in another Lane as exported from Studio One.
* Fixed: File reference converted from Reaper could contain mixed slashes (missing audio in Studio One).
* Fixed: Top level buses are now created as well (Studio One source).

## 1.1.3

* Fixed: A DAWproject which did not confirm to the project XML schema could not be converted but only a warning should have been displayed.
* Fixed: A DAWproject which contained a VST 2 device with an empty (preset) name could not be converted.

## 1.1.2

* New: Only set DAWproject tracks to hybrid if both audio and MIDI is present.
* Fixed: Fixed a crash when a Reaper project contained an empty node.
* Fixed: An error was shown if the last Reaper top track was set as the end of a folder.
* Fixed: Wrong message was logged when presets were about to be saved.

## 1.1.1

* Fixed: Workaround for incorrect color format in Studio One exports.

## 1.1.0

* New: Added more logging and cancellation option when compressing audio files into a DAWproject.
* New: Implemented converting looped audio clips in both directions.
* New: Added support for OGG files when converting from Reaper.
* New: Added conversion of clip comments.
* Fixed: Converting VST3 states from Reaper could crash.
