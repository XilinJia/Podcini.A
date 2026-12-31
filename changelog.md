# 12.29.6

* further amended Statistics screen
	* include Todos of unplayed episodes 
	* added more chart colors
	* enabled more measures for Feeds and Months
	* in Months, enabled Combined charts for Durations, Counts, and Edits

# 12.29.5

* increased PlayUI update interval to 1 second
* fixed episodes filter on text
* in Statistics screen
	* in Overview tab, date navigation icons are properly colored
	* in Feeds tab, multiple measures can be selected from 
	* in Months tab, fixed the chart and added measure options

# 12.29.4

* improved media control buttons in notification panel, lock screen, and Android Auto
* likely fixed unlisted episodes not deleted when doing feed full update
* fixed some deprecations

# 12.29.3

* when playing next media, update widget in 5 seconds again with queue change
* decoupled media position updates in Player UI and DB, UI updates promptly 
* progress always updates to DB adaptively (max of 2% of duration or 5 seconds)
* in PlayerUI, tuned appearance of drag indicator
* some dependencies update

# 12.29.2

* in Episodes lists, amended Wide layout to have a full status icons
* fixed active queue not properly set when starting a new media from a different queue
* likely fixed issue "Widget sometimes restarts the just-finished episode" #24
* likely fixed issue "Widget queue does not update" #23
* media3 updates

# 12.29.1

* tuned efficiency of Player
* in EpisodeInfo and PlayerDetailed
	* chapters' and marks' timestampts are shown in flexible format
	* current chapter is highlighted
* disabled transferring synthetic feeds to other device (feed id may conflict)

# 12.29.0

* CaptionCue are included in transfering to other devices
* in Search for episodes, Transcript (text), Chpaters (title), Marks (note) are added to search criteria 
* in Search screen
	* feeds and episodes have separate critirea settings
	* search reacts to critirea changes
	* added InfoBar to show active critirea
* in PlayerDetailed, horizontal swipe does nothing if related queue or feed dones't exist
* added Chaptered mode in Facets
* in Episode filters, added accessibility
* in EpisodeInfo of not current media, tap on a mark plays the media at the mark
* some code refactoring

# 12.28.0

* in Library, 
	* added "Add local feeds" to menu, root is set to current volume
	* added "Top podcasts" to menu
	* added "Volume operations" to the menu if in sub-volume
* a new OnlineSearch screen, with feeds and media tabs
* movd "Remote" search functionality in Search screen to OnlineSearch
* added menu items to switch between OnlineSearch and Search screens
* avoided crash opening Reader page on an invlid html link

# 12.27.1

* further ensured keepInQueueAfterPlay when trying to auto remove from queue
* in menu of EpisodeInfo and PlayerDetailed, added refetch chapters (perhpas not really needed)
* in the Combo popup, click is effective on the whole row
* fixed crash when deleting a mark
* enabled downswipe from empty space in episodes lists
* some code refactoring

# 12.27.0

* added chapters for episodes from external apps
* chapters are obtained when opening EpisodeInfo or PlayerDetailed
* stop fetching chapters when start playing a media
* added accessibility in episodes from external apps
* accessibility is obtained during feed updates
* in episodes lists and EpisodeInfo, accessibiliity is shown if Member or Paid
* when streaming a Member or Paid, pop up confirmation
* chapters and accessibility are included in transfering to other devices
* PodciniLib upped to 1.2.0, external apps (if used) need to be updated for compatibility
* in PlayQueue setting, added "Keep in queue after playback", when set, media is not removed from the queue after playback
* in PlayerUI, ensure to fallback to feed image first
* some code refactoring

# 12.26.1

* show refresh action promptly in Library
* in EpisodeDetails
	* marks has option to show details, default to only timestamps
	* if some marks have notes, they are appended into Comments

# 12.26.0

* fixed again crash when setting multiple feeds to auto-enqueue/download
* in device transfer, tidied up sender/receiver dialogs
* marks can now be added with note
* in EpisodeDetails, click on mark timestamp seeks, on note opens mark edit dialog,
* DB migration is performed on first launch

# 12.25.0

* when refresh in Library or FeedDetails, show action promptly
* when using external apps is enabled:
	* MainActivity checks app locale, and if not in {en, en-US, en-GB}, prompt for setting
	* when getting media from external apps, default preferred locales are set to {en, en-US, en-GB}
	* when playing an external media, if preferred locale is not available, StreamChanger now allows to choose a locale
	* fixed StreamChanger not selecting muxed video when the source is all muxed
	* StreamChanger is scrollable
* when sending feed to other device, there is option to remove it locally or add a note for archive
* PodciniLib upped to 1.1.10, external apps (if used) need to be updated for compatibility
* Kotlin upped to 2.5.0, krdb to 3.3.8
* some code refactoring

# 12.24.4

* fixed local media not played with PlayerUI
* on swipe navigation phones, raised PlayerUI a bit from the bottom

# 12.24.3

* fixed crash again when setting multiple feeds to auto-enqueue/download
* in Library
	* filter resets on changes of languages, tags, and queues
	* if in sub volume, volume name is shown on top bar
* fixed select country list not shown in TopChart
* tuned some colors for better appearance in dynamic theme
	* if dynamic theme is set, full black is disabled
* revert back to Popup for common toasts

# 12.24.2

* fixed crash when setting multiple feeds to auto-enqueue/download
* fixed number editor not changing value

# 12.24.1

* amended permission request work flow, added local network permission for Android 17
* in Android 17, fixed receive content in Library
* make toast messages shown over any dialog
* explanation of requested permissions are add in Readme

# 12.24.0

* enabled refresh setting in FeedSettings for Live synthetic feed
* removed the shitty bottom sheet, made a custom sheet
* improved swipe efficiency in episode lists
* EpisodeInfo takes swipe actions: down closes it; left/right opens next/previous episode on list
* in header of FeedDetails, swpie down closes the screen

# 12.23.1

* further amended some TextField input behavior
* amended due time setting for Todos
* in AddToFeed dialog, there is an option to create a new synthetic feed
* introducing Live synthetic feed, updatable
* in Remote tab of Search screen
	* try to not get duplicates
	* show "Reserve all" only with a single searcher
	* "Reserve all" creates a live synthetic feed, with suggested feed type
* in FeedDetails Info view, show proper info for live synthetic feed
* some code refactoring

# 12.23.0

* migrated some Compose deprecations
	* updated Slider, removed ConstraintLayout
	* updated all BasicTextField and TextField, please report issues if you notice
* in Slider of PlayUI, show drag position when dragging
* amended expansion and collapse of bottomsheet
* in AlergDialogs, changed conditional showing of Confirm button to conditional enabling
* bumped gradle, AGP, Compose and some other dependencies
* some code refactoring

# 12.22.2

* amended Stream changer, fixed video not shown in PlayerDetailed

# 12.22.1

* transcoding progress is no longer toasted but shown in EpisodeInfo or PlayerDetailed instead
* when playing downloaded video file, ensure PlayerDetailed to show up
* in Download DIY, ensure use muxed is taken
* in Stream chooser, "Use muxed video" is turned to a checkbox, and is shown only when applicable

# 12.22.0

* ensure downlaoded separate av files don't take the same name
* added option "Separately" when exporting media with separate av files
* added progress toast for transcoding on export
* fixed cancel download
* added "Download DIY" action button (shown only in alt buttons menu), allowing choosing desired streams
* after download, ensure media size includes all related files
* some code refactoring

# 12.21.0

* downlaoding video is no longer forced to muxed video, av files (if available) are downlaoded according to quality settings in the feed
* straightened media file extension setting
* added experimental feature of exporting media files, accessible in menu of EpisodeInfo
* in MediaPlayer,
	* when deleting file of current media, is pause, will not auto-prepare for next
	* added routine to play separately downloaded audio/video files

# 12.20.1

* expanded download HLS function
* when downloading muxed video from external source, if not available, try audio stream
* in Error mode of Downlaods Logs screen, added "Retry all" in menu
* in FindFeed screen, navback icon on topbar navigates back or open drawer
* amended padding of navback icons

# 12.20.0

* enabled experimental feature of downloading media from CloudSound
* Reconcile in Download mode of Facets screen is temporarily disabled
* likely fixed bottom padding for some soft navigation bars
* episodes altButtons list not include duplicates, enabled some altButtons on remote episodes
* in a remote list, ensure playing an episode does not change the image
* when searching media from Apple, ensure to not get duplicates
* in Search screen
	* Stream buttons are set to Single in Remote tab
	* PAFeeds tab is not shown when empty
* Stream buttons in OnlineFeed are also set to Single
* action button in EpisodeInfo is set to Single
* episodes Trending sort has a minimum time interval of 5 day
* Kotlin upped to 2.4.21, krdb to 3.3.7
* gradle upped to 9.9.1

# 12.19.0

* fixed app taking full space of a window
* fixed keycode 85 not properly handled in older devices
* Tile service access is removed
* avoid fetch chapters when downlaoding external media
* PodciniLib upped to 1.1.8, external apps (if used) need to be updated for compatibility
* AGP upped to 9.5.1

# 12.18.0

* further amended Statistics overview. fixed average numbers, hide 0 measures
* improved slow start of Statistics screen
* in Library, ensure again not persisting sort on init
* use Podcini user agent for non-external sources, fixed some podcasts not updating
* PodciniLib upped to 1.1.7, external apps (if used) need to be updated for compatibility
	* some external media provides audio streams with lots of locales, causing error in app communications, in such case, only preferred languages are fetched
* some dependencies update

# 12.17.7

* in Library, avoid persisting sort on init
* in FeedDetails, button "likely related to the author" is disabled if author is unknown
* in EpisodeInfo and PlayerDetailed, under chapters, only timestamps are clickable, the titles are selectable
* in Bin mode of Queues, fixed opened EpisodeInfo not updating
* ensure EpisodeInfo update when opened from any screen
* added more measures to Statistics
* reformated Statistics overview
* hopefully all clickable texts are in button color

# 12.17.6

* in Library, show feed score only when scoreCount is above 0
* ensure separate x-86_64 build

# 12.17.5

* in OnlineFeed, if shared feed exist, "Episodes" button is changed to "Open feed"
* in episode list, added more attribute indicators to each
* in Library, added some attribute indicators to each feed
* in EpisodeInfo and PlayerDetailed, the feed title can be clicked to open FeedDetails
* in EpisodeInfo, open feed icon on the topbar is removed
* in MainActivity, when receiving intent, ensure to close EpisodeInfo and PlayerDetailed
* added separate x-86-64 build

# 12.17.4

* ensure Caption options icon in EpisodeDetails more responsive
* in captions popup, added toggle search icon on top bar to toggle search bar, only in expanded mode
* rearranged episodes sorts
* further amended buttons spacing in filter and sort dialogs

# 12.17.3

* update feed lastVisited in FeedDetails screen
* ensure Caption options icon in EpisodeDetails not impact UI
* in popup of captions
	* added toggle text only icon on top bar
	* in search bar, changed Search to search forward/backward
* in episode sort, added Rating and Rating date
* in filter and sort dialogs, changed grids to flow rows, and adjusted some lauouts
* corrected some improper icon paddings

# 12.17.2

* set episode to Error on build or update when downloadUrl is null or blank
* record action when setting episode to Again or Forever (for stable feed scores), DB migration is performed
* in Feed sorting dialog
	* added summary text in each category
	* in property sorting, added Visited, Played from
	* in date sorting, added Rated
* in Feed filter dialog
	* minor layout adjustments
	* auto-enqueue and auto-download are merged into one
* in drawer, PlayerUI holder doesn't take more space
* minor dependencies update

# 12.17.1

* removed unnecessary reference to duration floor and ceiling in AutoDLEQ
* in feed auto-enqueue/download settings, auto-downloadable filer is no longer necessary
* in episodes filter popup, added reset icon for duration and pubDate filters
* some drawable icons are replaced with available material icons

# 12.17.0

* fixed changing swipe action not properly reflected
* episodes Trending sort has a min time interval of 1 day
* in Library, full refresh prompts for confirmation
* straightened handling of parameters in episodes filter
* added publish date filter for Episodes
* in Facets screen,
	* in History menu, removed clear history
	* corrected date filter for History
	* in infobar of New and History mdoes, added calendar icon to toggle date filter
* items in History of Facets and FeedDetails now include episodes above Unplayed with time settings of completion, start, played, state, rating, comment, and download
* in the drawer
	* added Podcini title
	* counts in Library and Queues are layered
	* on Facets, instead of count, added 2 icons: New and History
	* "Add feed" is merged into Search

# 12.16.4

* confirm dialogs are no longer extra wide
* in Todo dialog, title is extracted from the note, no longer needs separate input, DB migration is performed
* in the drawer
	* items clickable on the text only, not the whole row
	* on Logs, instead of count, 2 icons are added: recent logs, and memory usage
* "Show memory usage" is removd from Library memu
* fixed parsing date with single digit
* in Player
	* if media streams are empty, set player to Stopped
	* removed the Error status
	* some player toasts are translatable

# 12.16.3

* improved DB performance in receive feed/episodes and feed cleanup
* in menu of Library screen, added "Show memory usage"
* after subscribe, if feed has multiple pages, toast confirmation
* when renaming synthetic feed, fixed crash, ensure dialog scrollable
* amended some small text size

# 12.16.2

* in "refresh complete feed"
	* now gets all pages of the feed
	* largely enhanced performance, proper for large feeds with thousands of media
* show progress in feed refresh
* in OnlineFeed, after subscribe, if feed has multiple pages, toast about complete refresh

# 12.16.1

* amended action buttons alternatives
* in Player
	* ensure to properly handle audio protocols
	* if external client fails to build media source, break out early
	* toast use muxed video only on fallback status
	* pause video doesn't re-expand PlayDetailed
* tuned modes and quality settings in FeedSettings
* disabled downloading SoundCloud media
* in Stream Composer
	* if attribute has a single option, show the option
	* fixed setting for muxed video
	* enabled audio streams when feed has no video
	* added protocol selection for audio streams
* amended layout of QueuePicker from widget

# 12.16.0

* PodciniLib upped to 1.1.6, external apps (if used) need to be updated for compatibility
* when binding with an external app, if rejected, ensure to continue with null
* amended chapters loading from remote media, likely fixed abnormal timeout error
* in EpisodeInfo, 
	* if podcasting2.0 chapters are available, Download chapters button is shown (normally chapters are fetched at play time)
	* clicking on a time code seeks or play-seeks the right media
* in transcript options list, added icon to copy to clipboard, url is not shown
* in Player, amended user agent setting, likely improved YT streaming
* in Stream composer, added "Use muxed video" option
* improved switching from audio-only to video
* fixed Cancel button not cancelling download
* reworked media downloader
* enabled downloading media from external sources (experimental)
	* content to download is based on settings in the feed
	* if set for audio-only, the audio with preferred quality is downloaded
	* if set for video, only muxed video is downloaded
* set R8 to keep app code, fixed widget not playing, and perhaps other related issues
* code refactoring and reorganization

# 12.15.0

* in episode actions
	* Remove from queues are shown only when applicable
	* removed "Remove from history"
* in episode lists, some multi-select options are shown only when applicable
* added "Delete captions" in episode actions and multi-select menu, shown only when applicable
* in transcript selections, check box is replaced with Download icon
* in Feed settings, added "Trim episodes by (order)", default to "Publish date descending", can be set to current sort order
* if "Limit episode" is set to nonzero in the feed
	* if trim order is not "Publish date descending", full refresh fetches all the episodes
	* episodes are trimmed using the trim order on refresh or full refresh
* some code refactoring

# 12.14.6

* fixed misbehavior of auto-enqueue: episodes added to all queues involved, introduced in 12.14.4

# 12.14.5

* likely fixed misbehavior of auto-enqueue
* amended crash report writer
* R8 full mode is on

# 12.14.4

* fixed deleting timestamp marks
* in Logs screen
	* in DeletionLog popup click on the url opens the page and long-click copies it to clipboard
	* all shared logs other than Success are individually deletable
* in Player, added force reset on some errors
* some code refactoring and cleaning

# 12.14.3

* amended external clients connections/reconnections, avoid race conditions
* popups with list of episodes assigned with a max height
* enhanced efficiency for episodes lazy lists by separating out from PullToRefresh when not needed
* ensure proper initialization in OpmlBackupAgent

# 12.14.2

* streamlined handling of shared media, likely fixed error adding external media
* ShareReceiverActivity UI is floating
* in Shared view of Logs screen, 
	* enabled delete individual log
	* tuned existing media popup, dismissable

# 12.14.1

* DB migration is performed to change feed type from "YOUTUBE" to "YouTube", affecting only YT feeds subscribed from older versions
* further tuned keyboard behavior
* in Player, fixed skip intro
* amended the large widget
	* playing in widget is audio only
	* ensure episodes list stay stable
	* fixed opening EpisodeInfo and PlayerUI
* on topbar of Logs screen, added count of logs
* in feed updater, ensure all errors are logged to the feed
* feed Origin filter is now case sensitive
* amended app initialization
	* external service clients are only built when needed
	* DB monitoring is only set up when needed
	* creating notifications channels is moved to background

# 12.14.0

* in OnlineFeed, improved routine for checking existing feed
* ensure stream/play buttons react promptly
* in YT captions meta list, kind is shown, "asr" is auto-generated
* amended captions popup into an overlay
	* when expanded, there is a search bar to search and jump to the caption with the string, repeatable search forward
* ensure keyboard closes on complete or cancel
* in FeedSettings, enabled force change feed type by long-click
* in Settings->Playback, when changing cache size, pop up confirmation for app restart
* in MediaPlayer, on Access denied (403) error, prompt to try again
* ensured again to filter properly Download swipe action
* ensure debug logging can show up in release app
* some code refactoring

# 12.13.3

* on captions popup, help and captions are shown exclusively
* amended availability conditions of some swipe actions
* in SharedActivity, if first external client is null, added delay for second attempt
* in Statistics, 
	* Daily/Monthly episodes opens in the full-featured Custom mode in Facets screen
	* in FeedDialog, added open episodes in Facets screen
* FeedDetails no longer access Statistics for all feeds
* corrected title of dates filter dialog

# 12.13.2

* on captions popup
	* added Help icon to show instructions on caption mismatch
	* show captions start offset value on top
	* long-press the Focus button sets caption start
	* height expansion has 3 levels
* fixed media caption start position not being live updated
* in FeedSettings, added setting transcript start, used to offest captions when the setting at the media is not set
* when seeking from captions, ensure start offset is factored in
* in swipe actions, added "Reset played position"
* some code refactoring

# 12.13.1

* the captions popup
	* is added with Close icon
	* only closes on press of the Close icon
	* allows operation outside of the popup
* improved caption index search on seek
* in PlayerDetailed and EpisodeInfo, fixed possibly building description webview multiple times
* put more small db writes into IO dispatcher
* on some player errors, remove cached media specs
* cleaned out some redundant operations on play/pause in MediaPlayer
* on feed full refresh
	* ensure to update episodes' transcript meta and aiContent
	* ensure episodes' full description are not reset
* ensure to update feeds' medium and aiContent on refresh
* some code refactoring
* some dependencies update

# 12.13.0

* in MediaPlayer, 10 most recent media specs from external apps are cached in memory, auto removed when expired
* improved Stream composer in PlayerDetailed
* ensure to properly clear media cache
* db related task in getNextMedia is moved to IO dispatcher
* tweaked user agent string, and set headers in http/cronet engines for media3
* in Session view of Log screen, click on a log copies it to clipboard
* PodciniLib upped to 1.1.5, external apps (if used) need to be updated for compatibility
* NDK upped to 30.0.16248370
* some code refactoring

# 12.12.1

* fixed UI hiccup when start playing a new media
* fixed treating expire timestamp in urls as in milliseconds
* further ensure video stream is not assembled when plugged in to Auto

# 12.12.0

* reworked Android Auto routines
	* categories include all queues and most recent 5 feeds, 
	* on play, force audio only
	* fixed audio focus issue
	* improved car connect detection
* in Settings->User interface, removed "show errors" and "print logs", added log level setting with intro text
* in PlayerDetailed, if audioOnly is pressed, ensure to strip away video stream even the feed is set to play video
* in change stream dialog, corrected bitrate option not shown when only one option
* in Play app:
	* improved casting detection 
	* when casting video, ensure to use muxed video stream
* improved release app efficiency related to debug logging
* Kotlin upped to 2.4.20, krdb upped to 3.3.6
* AGP upped to 9.4.1
* some dependencies update
* some code refactoring

# 12.11.1

* amended transcript popup 
	* can be enlarged or shrunk with icon on top right
	* scrolls to curIndex (if available) on open
	* auto scroll if playing (independent from Caption On)
	* auto scroll is turned off on manual scroll or multi-select
	* auto-scroll can be toggled with the icon on the top left
* on topbar of EpisodeInfo
	* added item to fetch transcript (only applicable for external media)
	* evened out items spacing
* in MediaPlayer
	* when error on playing external media, toast about playing again or reset clients connection
	* when playing curMedia after stream url expire time, ensure to refetch stream url
	* in onPostPlayback, no longer clear external source media transcript meta data
* fixed "Has transcript" in episodes filters.
* added "Has captions" in episodes filters and in Facets screen
* transcript meta data of external source media are cleared on expire in PlayerDetailed and EpisodeInfo
* added time stamp in toasts of client connects/disconnects
* some code refactoring

# 12.11.0

* initialization is moved out of app onCreate
* in MainActivity
	* initialization is performed in IO dispatcher
	* use custom startup screen in place of system splash screen, showing dynamic messaging
* added support of more Podcasting 2.0 attributes, including chapters, medium, image, funding, guid, txt
	* db migration is performed on first launch, may take a couple minutes with large DB
* in feed updater, handle null feed type as normal podcast
* not inherit feed type when importing DB from AntennaPod
* medium (if available) is marked in FeedDetails and OnlineFeed, AI content is marked in FeedDetails, OnlineFeed and EpisodeInfo
* podcast funding is enabled in FeedDetails
* amended transcript popup
	* text in full brightness if caption is not switched on
	* selection is no longer on text, but captions can be multi-selected
	* once selected, bottom button adds the text into comment, and the first start position onto a mark
* added "Has transcript" in episodes filters and in Facets screen
* in FeedSettings, when changing video mode or av qualities, ensure curMedia is reset properly
* adjusted items in topbars in PlayerDetailed
* fixed possibly getting rejected when loading some feed/episode images
* disabled audio offload toasts
* large cleanup of unused and legacy resources
* some code refactoring

# 12.10.1

* in Player onPostPlayback, ensure to persist status and clear external source media transcript meta data
* in Player pipeline, tuned to ensure cached data source not open multiple times on url redirect
* the url in transcript options is truncated to one line, click on it copies the full url to clipboard
* fixed parsing some vtt transcript timing
* extracted speaker in vtt and srt transcripts
* added plain text transcript parser
* show-transcript icon is moved to the top bar of PlayerDetailed and EpisodeInfo
* the caption icon in PlayerDetailed can be long-clicked to set current player position as transcript start
	* useful when an intro is added to the start of media after the transcript was produced, causing a position mismatch, iHeart is notorious on this?
	* added helper toast when selecting a transcript
* amended and tidied up transcript popup
	* ensured proper actions on text selection 
	* if shown from PlayerDetailed and caption is switched on, current caption is highlighted, every caption is seekable on click

# 12.10.0

* added support of Podcasting 2.0 transcripts, options are persisted at time of subscription or update
* added support of youtube captions (via ut.urn), options are only obtained when the media is played
* transcript options can be shown and selected in PlayerDetailed or EpisodeInfo
* in PlayerDetailed, the selected transcript can be shown as captions
	* 3 captions (previous, current and next) can be shown, seekable on click
* transcript or joined captions can be shown on a popup from PlayerDetailed or EpisodeInfo
* consolidated episode share into ShareDialog, added share transcript and captions (if available)
* in player pipeline, user agent is set to resolve some redirect rejections
* tuned player reaction when preferred languages are changed in a feed
* added auto-reconnect mechanism for external source clients
* fixed some podcast url type not properly detected when adding podcast
* improved mp4 media chapters fetcher
* upped PodciniLib to 1.1.4, external apps (if used) need to be updated for compatibility
* some dependencies update
* some code refactoring and modernization

# 12.9.5

* ensure cleanup when an external client disconnects/dies
* if died or disconnected, external clients reconnect on app resume
* in Shared error mode of Logs screen, clicking on a log will check existence and prompt
* update synthetic feed summary when new episodes are added to or erase from it
* minor code refactoring

# 12.9.4

* ensured further accesses to player in Main dispatcher

# 12.9.3

* fixed crashes due to accessing player from IO dispatcher
* fixed DeadObjectException when toasting about external client disconnect

# 12.9.2

* created a separate "legacy" flavor by compressing libs to generate smaller apk's, only for apk-size conscious people
	* downside is the install size is larger and first launch somewhat slower
	* note: you can download/install any one and re-try another one, they are inter-changeable, except that the v8a apk's don't work on older phones (which perhaps don't exist now given minSDK required for the app is 26), or on a Chromebook.
* some code refactoring
* some dependencies update

# 12.9.1

* reworked some states handling in Queues screen, likely fixed issues of changing names and adding/removing queues
* some code cleaning and refactoring
* AGP upped to 9.4.0, gradle upped to 9.7.1, and  some dependencies update

# 12.9.0

* in Logs screen
	* clearing SubscriptionLogs is disabled (needed in future subscription events)
	* on start, download logs older than 30 days are trimmed
* enabled compact DB on launch, to compact DB if 50% allocated space is not used, not triggered often though
* crash report from previous version is cleared
* ensure proper reactions to play/pause demand from external controls
* in FeedSettings, moved "enable second algorithm" after the first algorithm
* in media Player, removed obsolete broadcasts
* code refactoring and restructuring

# 12.8.7

* hide PlayerUI when no media to play
* in feed settings, show AudoEQDL policy options when setting for multiple feeds
* in FeedDetails, when remove the feed, navigate back to previous screen
* in Logs screen, mode icon is used as the navigation icon, logs are live updated, efficiency improved
* in Library, subPrefs is changed into a flow

# 12.8.6

* further amended MainScreen config to avoid hiding PlayerUI on down swipe
* adjusted FeedUpdater to ensure external clients are ready before starting
* when PlauerUI is hidden, click on "PlayerUI in the drawer" at bottom also restores it
* fixed crash when removing feed with special characters in first 100 letters in description

# 12.8.5

* on playback start, correct all applicable media duration if difference is greater than 5 seconds
* in updateFeedFull, avoid resetting episode duration if status greater than Progress 
* amended MainScreen config to avoid hiding PlayerUI on down swipe
* adjusted routine binding with external source apps
* in onResume of MainActivity, popup confirm message if "Use external apps" is set but no apps are connected
* in MediaPlayer, 
	* fixed forcing cronet engine on Android 12 or newer
	* fixed crash when creating the second player
	* ensure Pause button in episodes lists is tied to the player
	* disabled speed setting at renderer level (device dependent nature)

# 12.8.4

* amended coroutine scope for binding with external source apps
	* likely fixed external client unavailable on feed updates
* in FeedUpdater, when external clients not bound, avoid running normal podcast routine on feed from external sources
* Close icon on toast popup clears all current toasts in queue
* likely fixed again possible PlayerUI flickers on start
* fixed repeat for Stream/Play
* in popup menu on Long press of Pause button, added "Repeat this", and removed irrelevant options
* in Speed settings popup, removed "Repeat current media"

# 12.8.3

* correct media duration (if invalid) on start of playback
* exclude play-services-cronet in media3, for f-droid build

# 12.8.2

* fixed error playing downloaded file
* player buffer updates on a flow every 5 seconds
* in PlayerUI
	* skip forward text is shown on top of Skip button (consistent with other single clicks)
	* button positions and buffer indicator are adjusted
* in AVPlayer screen, changing speed in video player is reflected in PlayerUI
* likely fixed possible PlayerUI flickers on start
* show updated duration (when invalid) in episodes list and playerUI
* in OnlineFeed, ensure "Likely removed" list has not duplicates
* cleared dependency on compose runtime in non-UI routines
* re-worked curMedia monitoring
* improved list info calculation
* some adjustment in FeedSettings
* some events removed and some code refactoring, 

# 12.8.1

* in Remote tab of Search screen, fixed issue with multiple searchers
* fixed position saver interval not reset on new media
* ensure to cancel prior schedule when changing a timer or due time of a Todo
* tuned toasts when binding external client
* amended use external apps text in Settings
* reordered FeedSettings
* theme changing is live, no restart needed
* wifi sync is turned off, antique version
* some code cleaning and refactoring

# 12.8.0

* in FeedSettings screen, enabled Audo-enqueue/download policy setting when setting for multiple feeds
* added a more versatile episodes sorting routine 
* enabled feed based sorting in most modes of Facets screen
* changed "Views per day" to "Trending" and enabled the sorting (if supported) in FeedDetails and Facets screens
* amended Todo editing
	* due time setting is in one field, needs to be confirmed
	* episode will play at due time only when Notify is checked
* in Timer editing, due time setting is in one field
* in Overview of Statistics, fixed today's date
* appAttribs and appPrefs are made into flows
* in Remote tab of Search screen
	* search needs to be manually initiated
	* added Apple searcher for episodes, search strictly on title
* playback streaming migrated to supporting http/3/2/1.1 auto switch, better for high-latency networks
	* only non-authentication based proxy is supported (someone please verify)
* removed redundant initialization in EpisodesDownloadWorker, FeedUpdateWorker and MediaButtonReceiver
* some code refactoring

# 12.7.1

* tuned app initialization
* timers are only allowed to be set to the future
* in Timers view of Facets screen, fixed crash when auto clearing old timers
* added Episode action "Add Todo" to restore adding todos to episodes
* amended Todos display and editing
* in OnlineFeed screen, fixed error on Subscribe and exit
* some code refactoring

# 12.7.0

* corrected position saver interval setting based on 12.6.3
* pause player and cancel position saver after multi-rounds of same position
* fixed possible infinite loop of open/close cache data source
* fixed issues with playing with a timer
* in Toast popup, added Close icon to clear currently shown
* amended OnlineFeedItem
* in TopChart screen, 
	* ensure first search results are based on the selected country
	* improved country selection popup
* in FindFeeds screen
	* added result counter near the top
	* search results are cached
	* added "Apple deep searcher" to scrap websites for hidden feedUrl's, slower, excluded from Combined searcher

# 12.6.3

* ensure external client is available in ShareReceiverActivity
* in media player
	* disabled VBR indexing, likely the culprit for startup delays on some media
	* if useAdaptiveProgressUpdate is set, position saver interval is 2% of duration adjusted with speed, and reset on speed change
* in PlayerUI, buffer value is reset on start of new media
	
# 12.6.2

* ensured when adding comment in an media, no new timestamp is added within 30 minutes from last edit
* ensured deletion log id of an episode/feed is set to its id
* in Deletions view of Logs screen, logs are sorted by deletion date descending
* in FeedDetails screen, show past deletion logs of the feed if any

# 12.6.1

* likely fixed external clients possibly not ready when updating feeds
* in feed Updater, ensure the correct feed id is added in the log for external feeds
* in Logs screen, ensured again past superseded Shares and Downloads logs are not shown
* in Info view of FeedDetails screen, removed languages, added parent volume and associated queue
* when adding comment in an media, a new time stamp is added only if it's more than 30 minutes from the previous time stamp
* upped Compose and some other dependencies

# 12.6.0

* Feed auto download/enqueue specs are moved to a separate DB model, DB migration is performed on app update
* rearranged FeedSettings, and added "Enable second algorithm" for auto-download/enqueue
* Second algorithm is enabled in auto-download/enqueue routine
* improved handling of feed flow in FeedDetails screen
* in the popup from speedometer on the Player UI, added helper text
* in Settings->Playback, removed those redundant settings that can be more conveniently set from the speedometer on the Player UI

# 12.5.12

* fixed filter again in Facets screen,
* when manually setting episodes to Skipped, Passed, Ignroed, they are auto removed from queues
* in MediaPlayer, when checking duplicates, not set curEpisode to Ignored when duplicates were set to ignored
* integrated simplified Chinese translation (someone did for Podcini.X - thank you, and please identify yourself)

# 12.5.11

* in Facets screen, fixed filter and sort, and disabled the buttons in modes not relevant
* Feed title sorting for episodes is only available in Queues screen
* added "Feed score" and "Feed score count" sortings for episodes in Queues screen
* disabled sorts of View counts, views per day, Like count in FeedDetails and OnlineFeed screens for feed not supporting them
* in FeedSettings, volumes are sorted by name in parent volume popup
* in History mode of FeedDetails and Bin mode of Queues, Play/Stream buttons are set to Single
* in FeedUpdate, avoid changing feed title that can remove tab appendix on a YT feed
* minor dependencies update

# 12.5.10

* in MediaPlayer, when checking duplicates, episodes with same title are always added as Related regardless of duration
* amended/fixed clip recording, added toast on media from external sources not supported
* in OnlineFeed, ensure to toast error when given url has not valid page
* modernized the parse date routine
* in FindFeed screen, fixed setting of "Search all sources"

# 12.5.9

* in OnlineFeed screen
	* if feed exists, "Limit episodes" row is not shown, number of episodes in existing feed is shown
	* if the existing feed has a different url, "Update url" button is shown, which updates the feed's url and opens it
* in Library, reset language filter when feeds are added/removed
* in MediaPlayer, when checking duplicates, duration is checked to be close
* in EpisodeInfo, show last played date if set
* ensured when receiving feeds from other device, feeds are put to the current volume
* some code refactoring
* updated media3
	
# 12.5.8

* fixed issue of external audio media bypassing player cache during playback
* in Logs screen
	* past superseded Shares logs are not shown
	* in Downloads details popup
		* Open button is present also for failure download
		* Redo is changed to Retry, and is present for failure download
* texts in OnlineFeed screen are selectable

# 12.5.7

* further amended Logs screen
	* replaced mode title with icon
	* added switch in Session, Downloads and Shares modes to show success/error logs only
	* in Downloads mode
		* past superseded items are not shown
		* Redo action is moved to the dialog
	* reformatted details dialogs
	* Clear logs is moved to the menu
	* EpisodeInfo opened from Logs screen does not have a Close icon
* some code cleaning, and removed most ordinal references in enum classes

# 12.5.6

* in Shares mode of Logs screen
	* click on a Success log with missing feed/episode turns it into Missing status
	* click on a Error/Missing log opens the share dialog
	* fixed crash on log handled by an external app
* in Downloads mode of Logs screen, details of a Success log are shown on popup
* in FeedSettings, fixed edit url not persisted
* not toasting "new episode duration less than 1 second"

# 12.5.5

* in StreamChanger popup, added Protocols for video streams, and only selecting bitrate or resolution activates Confirm
* tuned player buffer sizing for faster starts and little hiccups
* in Library:
	* amended feed origin filters and fixed crash
	* reset language filter when feeds are added/removed
	* when receiving feeds from other device, feeds are put to the current volume
* made toast show up in front of others
* in Search screen, ensure to add all query strings to history 
* fixed reminder of past due media showing too often (interval should be at least 24 hours)
* disabled Download option in action button's alternative menu for media from external apps (not supported yet)
* in Settings->Network and Storage, setting refresh interval to 0 no longer pops up confirm action
* tuned some initialization procedure
* some code refactoring

# 12.5.4

* toasts defer to confirm actions, and are stripped off tags
* error toasts duration back to 3 seconds
* added locked/unlocked on toast popup, when locked, toasts stay for up to 1 minutes
* fixed StreamChanger for PeerTube media
* fixed invalid video sources in PeerTube together with external app PeerPop (update needed)

# 12.5.3

* toast messages are queued (no longer overriding) and shown with max of 3 at a time
* increased error toasts duration to 5 seconds
* confirm actions are also queued (no longer overriding) and shown one at a time
* in media swipe actions, added "Set due date" action for Again, Forever and Later media
* in media lists, Forever media is also shown with a due date

# 12.5.2

* in Facets screen, added mode Due for all Again and Forever media past due
* in Auto-download/enqueue algorithms, due Again and Forever media are no longer added to queue (Later media remain unchanged)
* in MainActivity, a reminder of past due media is shown every day, which opens the Due mode in Facets screen

# 12.5.1

* in PlayerDetailed, ensure force-video and audio-only icons show for proper media in synthetic feed
* in MediaPlayer, not unset force-video in pause
* in PlayerUI
	* increased distance threshold for the horizontal swipe
	* removed sample rate info
* EpisodeInfo opened from Queues, Search, and Facets screens shows feed icon in topbar
* in Logs screen, changed "Subscriptions" to "Deletions", and the icon

# 12.5.0

* fixed force video
* improved handling of switch between force video and audio only 
	* force video persists with the media, audio only (in a prefer-video feed) applies when current media is not changed
* in PlayerDetailed
	* replaced external media panel with "Change stream" in the menu, shown only on applicable media
	* added StreamChanger popup, where if applicable, one can change locale, codec and biterate for audio, and video codec and resolution for video
* some code refactoring

# 12.4.15

* in MediaPlayer,
	* ensure to reset preferred locale, codec and bitrate on new episode
	* when eligible audio streams list is empty, toast about languages availability and preference
* if a media set to "Audio only" resorts to muxed video, video is shown in PlayerDetailed
* amended Preferred languages settings and added note in Settings->Playback and Feed settings
* some dependencies update

# 12.4.14

* added description in SubscriptionLog
* in OnlineFeed
	* ensure to show all prior cancellation logs (if any) possibly related to the feed 
	* if feed was previously unsubscribed but preserved (frozen), shows the preserved
* Note, to unfreeze a feed
	* first set the feed to a normal parent volume (or none) in the settings, then enable update
	* do "Refresh complete feed" from the menu in FeedDetails screen
* some code refactoring

# 12.4.13

* avoid reset playback of current media when feed changed is unrelated
* "Use muxed video" is changed to "Prefer muxed video"
* fixed OnlineFeed might get open twice when sharing feed from other apps
* in OnlineFeed
	* further improved handling existing feed from external app
	* ensure to show prior cancellation logs (if any) of the feed from external apps 

# 12.4.12

* amended VideoMode dialog
	* confirm is needed to set the option
	* in VideoMode setting of a feed, added "Use muxed video" option if use video, to use the muxed video stream
		* even if it's not set, if separate audio/video is not available, muxed video stream is the last resort
		* the option is currently only applicable to sources from UT.urn (others don't have separate streams)
* force reset playback of current media when feed VideoMode, audio quality, or video quality changes
* in PlayerUI, resolution is shown when playing video
* not throwing exception when client provides empty eligible audio stream list
* likely fixed clients mal-functioning after toggling "Use external apps"
* corrected color of error toasts
* some code refactoring and cleaning

# 12.4.11

* in Search screen, catch exception when search string contains special characters the DB doesn't accept
* when PlayerUI is swiped away, note "Player UI is in the drawer" at bottom of main screen
* on "Use external apps" in Settings->Network and Storage
	* amended summary text
	* on toggle, ensure disconnecting services and force reset playback of current media
* toasting of audio offload switching is no longer tied to a media
* some toast tuning and code refactoring
* AGP upped to 9.3.1, compileSDK upped to 37.1

# 12.4.10

* in PlayerDetailed, show external media panel even when playing
* in OnlineFeed, improved handling existing feed from external app

# 12.4.9

* in PlayerDetailed
	* added media url
	* external media panel is shown only when not playing 
	* when changing audio stream in the panel, clears the media from cache first
* both url in EpisodeInfo and PlayerDetailed are long-clickable for sharing
* in PlayerUI, fast rewind icon is changed to skipback and rewind icon (long-click rewinds to beginning)
* adjusted Feed scoring algorithm a bit: partially played media does not penalize if the media is given a higher rating than OK
* toasting of audio offload switching is no longer tied to a media
* some code cleaning and refactoring

# 12.4.8

* in SearchScreen, Remote tab is not shown if external apps are not used/connected
* in Remote tab of SearchScreen, ensure to clear cache and re-search when searchers are changed
* improved getting client by media, fixed PeerTube media not playing in Remote tab of SearchScreen
* added SearchScreen access in the drawer
* "Use external app" is now "Use external apps"
* some code refactoring

# 12.4.7

* in Remote tab in SearchScreen, on popup of "Reserve all"
	* the search string plus searcher names are suggested as the feed name
	* added option of feed type and hasVideo
	* fixed crash on confirm
* in FeedSettings
	* added setting (with note) for feed type if it is synthetic, which activates proper settings for audio/video prefs
	* enabled audio/video qualities settings for synthetic feed
* added note in creating synthetic feed
* top searchbars are set for single line
* static circular progress indicators are set to animate
* some code refactoring

# 12.4.6

* in Remote tab in SearchScreen
	* added searching indicator on infobar
	* in menu, added "Reserve all" (shown only when search is complete) to save all the media to a synthetic feed
* when playing a remote media, it's automatically saved in synthetic feed "Remote history"
	* applicable to media in Remote tab in SearchScreen and Episodes mode of OnlineFeed screen
* untoast "set player buffer"

# 12.4.5

* likely fixed possible run time error when changing player buffer

# 12.4.4

* improved player buffer and made it dynamically set based on play speed
* one media list in Remote tab in SearchScreen is cached, re-search is not needed when come back

# 12.4.3

* ensure player position functions when playing from Remote tab of SearchScreen or Episodes mode of OnlineFeed screen
* added global qualities settings for audio and video (if any installed external app supports) in Settings->Playback

# 12.4.2

* in Remote tab of SearchScreen, disabled swipe actions (not applicable)
* Amended create/rename synthetic feed
	* name entry field is limited to one line
	* created feed is set to the current volume
* limit name entry field to one line in create/edit volume
* fixed possible crash when shelve episodes to a synthetic feed
* added note on selecting proper feed in add-to-synthetic-feed dialog

# 12.4.1

* PodciniLib upped to 1.1.2, external apps (if used) need to be updated for compatibility
* fixed video not showing from Remote tab of SearchScreen
* when tap on Pause in PlayerUI, not open PlayerDetailed when playing video
* gradle upped to 9.6.1, AGP upped to 9.3.0

# 12.4.0

* adopted improved API in PodciniLib 1.1.1
	* external apps (if used) need to be updated for compatibility
	* search for playlists and individual media is enabled
* added SoundCloud support via external app CloudSound
* in SearchScreen
	* changed advanced settings to a menu
	* added Remote tab for results of online media (via external apps only)
		* only performs search when the tab is open
		* media list limited by 1000, sortable
		* each media is playable (stream) and preservable
* in Episodes mode of OnlineFeed screen 
	* added sorting for episodes
	* fixed media possibly not playing when feed comes from external app
	* action button is no longer long-pressable
* in topbar of EpisodeInfo screen 
	* added a close button
	* disabled showHome button when episode is from an external app

# 12.3.1

* fixed issues of receiving shared media or feed from other apps
	* fix for YT channels should be combined with update of UT.urn app to 1.0.13

# 12.3.0

* removed hard-coded checks on youtube type
* added PeerTube support via external app PeerPop
* Feed origin filter is amended
* adopted improved API in PodciniLib 1.0.9 in handling external source
	* external app (if used) needs to be updated to 1.0.11 for compatibility
* ensure ShareReceiverActivity exits properly when done and when failed parsing shared external media

# 12.2.2

* in EpisodeInfo view, when Related is clicked, undo closing EpisodeInfo from 12.2.0
* in duplicate list, action button is not shown

# 12.2.1

* in OnlineFeed, fixed shared YT playlist not handled properly 

# 12.2.0

* in EpisodeInfo view, when Related is clicked, ensure EpisodeInfo is closed
* when an external media is shared, if it already exists, show the existing media or a list of existing duplicates
* some dependencies update

# 12.1.13

* when getting episodes from external app, break out early when number of episodes returned is smaller than requested
* PodciniLib upped to 1.0.8, external app (if used) needs to be updated to 1.0.10 for compatibility
	* feed simple updates breaks out more efficiently 
* amended toasts on external app connection
* some code refactoring

# 12.1.12

* fixed wrongly fetching chapters on YT media but not on normal podcast
* added player error handling on corrupted streams
* added extractor factory in player creation pipeline

# 12.1.11

* improved efficiency of opening EpisodeInfo from a list
* ensure to re/de-register searcher from external app when the app is connected/disconnected
* fixed in external app issue of updating YT channel live tab

# 12.1.10

* simplified scroll position handling
* fixed list scroll position not stable on return

# 12.1.9

* on topbar of FeedDetails screen, 
	* enabled History icon in Info mode
	* border is added to feed image 
* in OnlineFeed screen
	* ensure feed options dialog popup only with multiple options
	* episodes limit input is no longer instant (tap on "Setting" is needed)
* ensure viewmodels are cleared on back-press
* in Library screen, fixed strange feeds sorting behavior on feed properties

# 12.1.8

* in OnlineFeed, before subscribe, allows selecting a YT channel tab, currently default or live (streams)
* PodciniLib upped to 1.0.7, external app (if used) needs to be updated to 1.0.9 for compatibility

# 12.1.7

* in OnlineFeed
	* fixed number of episodes showing 0 for normal podcast
	* after subscribe, "Subscribe" button turns to "Open"
	* error message is shown on reopen of an erroneous feed
* in feed full update, enhanced getting episodes in external app
* getting episodes from external app is limited by 5000
* minor code refactoring

# 12.1.6

* fixed null pointer crash in FeedSettings
* in OnlineFeed, fixed episodes count is capped around 100 when feed is provided by external app,
* in feed full update
	* fixed not getting older episodes if limit is set
	* fixed failure of getting updates from external app
* in FeedDetails screen, total episodes in info bar is updated after refresh
* PodciniLib upped to 1.0.6, external app (if used) needs to be updated 1.0.8 for compatibility
* some dependencies update

# 12.1.5

* amended short description for f-doird
* removed org.gradle.workers.isolation.default from gradle.properties, likely a problem for f-droid build

# 12.1.4

* adjusted media buffer a bit to mitigate possible YT media hiccups at higher speed
* ensure to cancel previous data source preparation when new request is launched
* in PlayerDetailed screen
	* fixed the defunct force-video button on the top bar (assembling video stream may take a couple seconds)
	* amended audio-only button on the top video bar (removing video stream and resetting audio stream)
	* note both buttons reset audio/video streams, taking a pause, 
	* setting to audio-only is only necessary to save bandwidth, otherwise, video continues to play when screen is off
* added media title natural sorting algorithm, applied in FeedDetails and Queues screens
* amended logging levels in callFailed
* Kotlin upped to 2.4.0 and krdb to 3.3.4, and other dependencies updates

# 12.1.3

* in FeedDetails screen, removed the redundant feed image in the header
* update screenshots in Readme

# 12.1.2

* dice icon in Queues screen continues to next in queue
* in FeedDetails screen, top-left button opens the drawer (use system back to return)
* in FindFeeds screen
	* top-left button opens the drawer (use system back to return)
	* "Advanced" is changed to a settings icon on the top bar, "Import OPML" option is removed (do that from Settings->Import/Export)
	* "Local" is changed to "Local folder"

# 12.1.1

* in FeedDetails screen, feed image in info bar is moved to the top bar, and toggles list/info modes on click
* dice icon on info bars is padded and transparent

# 12.1.0

* on Infobar of media lists, added dice icon to randomly play an item

# 12.0.7

* removed old db migrations
* no longer logging "No New episodes found for feed"
* built with/for SDK 37

# 12.0.6

* amended feed searcher handling

# 12.0.5

* made binding to external service app more resilient
* clarified toasts when external audio streams are empty
* in OnlineFeed screen
	* enabled swipe actions but only limit to applicable actions (only SearchSelected now)
	* disabled inapplicable menu items in multi-select mode

# 12.0.4

* fixed player possibly playing previous media from external source
* corrected enum class FeedType definition
* added compatibility check when loading an external service app
* PodciniLib upped to 1.0.4

# 12.0.3

* in media player, amended ERROR_CODE_IO_UNSPECIFIED error handling
* fixed local media not playing, adopted from Podcini.X
* PodciniLib upped to 1.0.3

# 12.0.2

* capable of handling multiple external server apps
* PodciniLib upped to 1.0.2

# 12.0.1

* corrected giving direct data source at native player creation
* disabled likely unnecessary uploading duration data when playing an episode
* fixed position not set properly when playing an episode midway

# 12.0.0

* first release
