package ac.mdiq.podcini.storage.model

import ac.mdiq.podcini.shared.Accessibility
import ac.mdiq.podcini.shared.EpisodeIPC
import ac.mdiq.podcini.shared.PodciniHttpClient.documentKtor
import ac.mdiq.podcini.shared.PodciniHttpClient.mediaKtor
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.storage.database.episodeById
import ac.mdiq.podcini.storage.database.feedsMap
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.database.upsertBlk
import ac.mdiq.podcini.storage.model.Feed.Companion.TAG_SEPARATOR
import ac.mdiq.podcini.storage.model.SubscriptionLog.Companion.takeCodePoints
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.MediaType
import ac.mdiq.podcini.storage.specs.Rating
import ac.mdiq.podcini.storage.utils.UnifiedFile
import ac.mdiq.podcini.storage.utils.clipsDir
import ac.mdiq.podcini.storage.utils.div
import ac.mdiq.podcini.storage.utils.durationStringAdapt
import ac.mdiq.podcini.storage.utils.generateFileName
import ac.mdiq.podcini.storage.utils.guessFileName
import ac.mdiq.podcini.storage.utils.mediaDir
import ac.mdiq.podcini.storage.utils.toSafeUri
import ac.mdiq.podcini.storage.utils.toUF
import ac.mdiq.podcini.utils.BROWSER_USER_AGENT
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.LogsFor
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.NetworkUtils.isImageDownloadAllowed
import ac.mdiq.podcini.utils.PODCINI_USER_AGENT
import ac.mdiq.podcini.utils.fullDateTimeString
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.parser.Parser
import io.github.xilinjia.krdb.ext.realmListOf
import io.github.xilinjia.krdb.ext.realmSetOf
import io.github.xilinjia.krdb.ext.toRealmList
import io.github.xilinjia.krdb.ext.toRealmSet
import io.github.xilinjia.krdb.types.RealmList
import io.github.xilinjia.krdb.types.RealmObject
import io.github.xilinjia.krdb.types.RealmSet
import io.github.xilinjia.krdb.types.annotations.Ignore
import io.github.xilinjia.krdb.types.annotations.Index
import io.github.xilinjia.krdb.types.annotations.PrimaryKey
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.http.userAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val TAG = "Episode"

private const val smartMarkAsPlayedPercent: Float = 0.95f

class Episode : RealmObject {
    @PrimaryKey
    var id: Long = 0L   // increments from nowInMillis()

    @Index
    var feedId: Long? = null

    var downloadUrl: String? = null

    var mimeType: String? = ""

    @Ignore
    val mediaType: MediaType
        get() = MediaType.fromMimeType(mimeType)

    /**
     * The id/guid that can be found in the rss/atom feed. Might not be set, especially in feeds from an external source
     */
    var identifier: String? = null

    var title: String? = null

    var accessibility: Int = Accessibility.UNKNOWN.code

    var shortDescription: String? = null

    var description: String? = null

    var transcript: String? = null

    var transcriptStartPos: Int = 0
    var transcriptIndex: Int = -1
    var transcriptMetas: RealmList<TranscriptMeta> = realmListOf()

    var captionCues: RealmList<CaptionCue> = realmListOf()

    var link: String? = null
    @Ignore
    val linkOrFeedlink: String?
        get() {
            return when {
                !link.isNullOrBlank() -> link
                !feed?.link.isNullOrEmpty() -> feed!!.link
                else -> null
            }
        }

    var pubDate: Long = 0

    var trackNumber: Int = 0

    var feedType: String? = null

    @Ignore
    val feed: Feed?
        get() = if (feedId != null) feedsMap[feedId!!] else null

    // parent in these refers to the original parent of the content (shared)
    var parentTitle: String? = null

    var parentURL: String? = null

    var images: RealmList<Image> = realmListOf()

    var aiContent: Boolean? = null

    var duration: Int = 0    // in milliseconds

    var position: Int = 0 // Current position in file, in milliseconds

    // info from youtube
    var viewCount: Int = 0

    var likeCount: Int = 0

    @set:JvmName("setPlayStateProperty")
    var playState: Int
        private set
    var playStateSetTime: Long = 0L
        private set
    var hasSetRepeat: Boolean = false

    var paymentLink: String? = null

    var isAutoDownloadEnabled: Boolean = true

    var related: RealmSet<Episode> = realmSetOf()

    @Ignore
    val tagsAsString: String
        get() = tags.joinToString(TAG_SEPARATOR)
    var tags: RealmSet<String> = realmSetOf()

    var clips: RealmSet<String> = realmSetOf()

    var marks: RealmList<Mark> = realmListOf()

    var podcastIndexChapterUrl: String? = null

    var chapters: RealmList<Chapter> = realmListOf()

    var chaptersLoaded: Boolean = false

    @set:JvmName("setRatingProperty")
    var rating: Int = Rating.UNRATED.code
        private set

    var ratingTime: Long = 0L
        private set

    @JvmName("setRatingFunction")
    fun setRating(r: Rating, setTime: Long = 0L) {
        rating = r.code
        ratingTime = if (setTime > 0L) setTime else nowInMillis()
    }

    var comment: String = ""
        private set

    var commentTime: Long = 0L
        private set

    var todos: RealmList<Todo> = realmListOf()

    /**
     * Returns the value that uniquely identifies this FeedItem. If the
     * itemIdentifier attribute is not null, it will be returned. Else it will
     * try to return the title. If the title is not given, it will use the link
     * of the entry.
     */
    @Ignore
    val identifyingValue: String?
        get() = when {
            !identifier.isNullOrEmpty() -> identifier
            !title.isNullOrEmpty() -> title
            downloadUrl != null -> downloadUrl
            else -> link
        }

    @Ignore
    var downloaded: Boolean
        get() = fileUrl != null
        set(value) {
            if (value) downloadTime = nowInMillis()
            if (playState == EpisodeState.NEW.code) setPlayState(EpisodeState.UNPLAYED)
        }
    var fileUrl: String? = null
    var downloadTime: Long = 0
        private set

    var lastPlayedTime: Long = 0 // Last time this media was played (in ms)

    var startPosition: Int = -1
    var playedDurationWhenStarted: Int = 0
    var playedDuration: Int = 0 // How many ms of this file have been played

    var timeSpentOnStart: Long = 0 // How many ms of this file have been played in actual time
    var startTime: Long = 0 // time in ms when start playing
    var timeSpent: Long = 0 // How many ms of this file have been played in actual time

    // File size in Byte
    var size: Long = 0L

    var origFeedTitle: String? = null
    var origFeeddownloadUrl: String? = null
    var origFeedlink: String? = null

    var playbackCompletionTime: Long = 0

    // if null: unknown, need to be checked
    var hasEmbeddedPicture: Boolean? = null

    var forceVideo: Boolean = false

    var repeatTime: Long = 0L

    var repeatInterval: Long = 0L

    @Ignore
    val isWorthy: Boolean
        get() = (playState != EpisodeState.IGNORED.code && comment != "")
                || rating >= Rating.GOOD.code
                || playState == EpisodeState.AGAIN.code
                || playState == EpisodeState.FOREVER.code
                || playState == EpisodeState.SOON.code
                || playState == EpisodeState.LATER.code
                || clips.isNotEmpty()
                || marks.isNotEmpty()

    constructor() {
        this.playState = EpisodeState.NEW.code
        playStateSetTime = nowInMillis()
    }

    // used only in LocalFeedUpdater
    constructor(id: Long, title: String?, itemIdentifier: String?, link: String?, pubTime: Long, state: Int, feed: Feed?) {
        this.id = id
        this.title = title
        this.identifier = itemIdentifier
        this.link = link
        this.pubDate = pubTime
        this.playState = state
        playStateSetTime = nowInMillis()
        if (feed != null) this.feedId = feed.id
    }

    fun updateFromOther(other: Episode, includeState: Boolean = false, includeDuration: Boolean = true) {
//        Logd(TAG) { "updateFromOther ${other.viewCount} ${other.title} $title" }
        if (other.images.isNotEmpty()) images = other.images
        if (other.title != null) title = other.title
        if (other.link != null) link = other.link
        if (other.pubDate != 0L && other.pubDate != pubDate) pubDate = other.pubDate
        this.downloadUrl = other.downloadUrl
        if (downloadUrl.isNullOrBlank()) setPlayState(EpisodeState.ERROR)

        setDescriptionIfLonger(other.description)

        if (other.transcriptMetas.isNotEmpty()) this.transcriptMetas = other.transcriptMetas
        this.aiContent = other.aiContent

        if (other.size > 0) size = other.size
        // Do not overwrite duration that we measured after downloading
        if (includeDuration && other.duration > 0 && duration <= 0) duration = other.duration
        if (other.mimeType != null) mimeType = other.mimeType

        if (!other.paymentLink.isNullOrBlank()) paymentLink = other.paymentLink
        if (other.chapters.isNotEmpty()) {
            chapters.clear()
            chapters.addAll(other.chapters)
        }
        this.accessibility = other.accessibility
        if (other.podcastIndexChapterUrl != null) podcastIndexChapterUrl = other.podcastIndexChapterUrl
        if (other.viewCount > 0) viewCount = other.viewCount
        if (other.likeCount > 0) likeCount = other.likeCount

        if (includeState) {
            rating = other.rating
            playState = other.playState
            playStateSetTime = other.playStateSetTime
            position = other.position
            playbackCompletionTime = other.playbackCompletionTime
            playedDuration = other.playedDuration
            hasEmbeddedPicture = other.hasEmbeddedPicture
            lastPlayedTime = other.lastPlayedTime
            isAutoDownloadEnabled = other.isAutoDownloadEnabled
        }
    }

    fun imageLocation(forceFeed: Boolean = false): String? {
        if (forceFeed || feed?.useFeedImage() == true) {
            val url = feed?.images?.firstOrNull()?.href
            if (!url.isNullOrBlank()) return url
        }
        return when {
            images.isNotEmpty() -> images[0].href
            feed != null -> feed!!.images.firstOrNull()?.href
            hasEmbeddedPicture == true -> fileUrl
            else -> null
        }
    }

    @JvmName("setPlayStateFunction")
    fun setPlayState(state: EpisodeState, resetPosition: Boolean = false, setTime: Long = 0L) {
        playState = if (state != EpisodeState.UNSPECIFIED) state.code
        else {
            if (playState == EpisodeState.PLAYED.code) EpisodeState.UNPLAYED.code
            else EpisodeState.PLAYED.code
        }
        if (resetPosition || playState in listOf(EpisodeState.PLAYED.code, EpisodeState.IGNORED.code)) position = 0
        if (state in listOf(EpisodeState.QUEUE, EpisodeState.SKIPPED, EpisodeState.PLAYED, EpisodeState.PASSED, EpisodeState.IGNORED)) isAutoDownloadEnabled = false
        if (state in listOf(EpisodeState.AGAIN, EpisodeState.FOREVER)) hasSetRepeat = true
        playStateSetTime = if (setTime > 0L) setTime else nowInMillis()
    }

    fun isPlayed(): Boolean = playState >= EpisodeState.SKIPPED.code

    fun hasAlmostEnded(): Boolean = duration > 0 && position >= duration * smartMarkAsPlayedPercent

    fun setDescriptionIfLonger(newDescription: String?) {
        if (newDescription.isNullOrEmpty()) return
        when {
            description == null -> description = newDescription
            description!!.length < newDescription.length -> description = newDescription
        }
    }

    fun setTranscriptIfLonger(newTranscript: String?) {
        if (newTranscript.isNullOrEmpty()) return
        when {
            transcript == null -> transcript = newTranscript
            transcript!!.length < newTranscript.length -> transcript = newTranscript
        }
    }

    fun compileCommentText(): String {
        val now = nowInMillis()
        return (if (comment.isBlank()) "" else comment.trimEnd('\n') + '\n') + (if ((now - commentTime).milliseconds > 30.minutes) fullDateTimeString(now) + ":\n" else "")
    }

    fun addComment(text: String, addition: Boolean = true, setTime: Long = 0L) {
        val now = nowInMillis()
        if (addition) {
            comment = if (comment.isBlank()) "" else (comment + "\n")
            comment += (if ((now - commentTime).milliseconds > 30.minutes) fullDateTimeString(now) + ":\n" else "") + text
            commentTime = now
        } else {
            comment = text
            commentTime = if (setTime > 0L) setTime else now
        }
    }

//    override fun toString(): String {
//        return ToStringBuilder.reflectionToString(this, ToStringStyle.SHORT_PREFIX_STYLE)
//    }

    fun fillMedia(downloadUrl: String?, size: Long, mimeType: String?) {
        this.size = size
        this.mimeType = mimeType
        fileUrl = null
        this.downloadUrl = downloadUrl
        if (downloadUrl.isNullOrBlank()) setPlayState(EpisodeState.ERROR)
        //        Logd(TAG) { "fillMedia downloadUrl: $downloadUrl" }
    }

    suspend fun mediaFileUriString(): String {
        val fileName = mediafilename()
        Logd(TAG) { "getMediaFileUriString: filename: $fileName" }
        val subDirectoryName = generateFileName(feed?.title ?: "NoFeed")
        var subDirectory = mediaDir.listChildren().find { it.name == subDirectoryName }
        if (subDirectory == null || !subDirectory.exists()) subDirectory = mediaDir.createDirectory(subDirectoryName)
        Logd(TAG) { "getMediaFileUriString subDirectory: ${subDirectory.absPath}" }
        var fileUri: String? = subDirectory.listChildren().find { it.name == fileName }?.absPath
        Logd(TAG) { "getMediaFileUriString fileUri: $fileUri" }
        if (fileUri == null) {
            var file = subDirectory / fileName
            if (!file.exists()) file = subDirectory.createFile(mimeType?:"", fileName)
            fileUri = file.absPath
        }
        Logd(TAG) { "getMediaFileUriString fileUri 1: $fileUri" }
        return fileUri
    }

    fun mediafilename(): String {
        val titleBaseFilename = if (title != null) generateFileName(title!!) else ""
        val urlBaseFilename = if (!downloadUrl.isNullOrBlank()) guessFileName(downloadUrl!!, null, mimeType) else ""
        var baseFilename = if (titleBaseFilename != "") titleBaseFilename else urlBaseFilename
        val filenameMaxLength = 220
        if (baseFilename.length > filenameMaxLength) baseFilename = baseFilename.take(filenameMaxLength)
        val ext = urlBaseFilename.substringAfterLast('.', "").takeIf { !it.contains("*") } ?: ""
        return "$baseFilename.$id.$ext"
    }

    fun isDownloaded(): Boolean {
        Logd(TAG) { "isDownloaded fileUrl: $fileUrl" }
        val url = fileUrl ?: return false
        return runBlocking { url.toSafeUri().toUF().exists() }
    }

    suspend fun fetchMediaSize(persist: Boolean = true, force: Boolean = false) : Long {
        return withContext(Dispatchers.IO) {
            var size_ = CHECKED_ON_SIZE_BUT_UNKNOWN.toLong()
            when {
                fileUrl != null -> size_ = if (fileUrl!!.isNotBlank()) fileUrl!!.toSafeUri().toUF().size() ?: -1L else -1L
                !isImageDownloadAllowed -> {
                    Logt(TAG, "fetchMediaSize need unrestricted network or allow image on mobile for fetchMediaSize")
                    return@withContext -1
                }
                force || !isSizeSetUnknown() -> {
                    Logd(TAG) { "fetchMediaSize querying network" }
                    val url = downloadUrl
                    if (url.isNullOrEmpty()) return@withContext -1
                    try {
                        val response = mediaKtor.head(url) {
                            userAgent(PODCINI_USER_AGENT)
                            header(HttpHeaders.AcceptEncoding, "identity")
                        }
                        if (response.status.isSuccess()) size_ = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
                    } catch (e: CancellationException) {
                        Logd(TAG) { "fetchMediaSize canceled" }
                        return@withContext -1L
                    } catch (e: Exception) {
                        LogsFor(TAG, id, "fetchMediaSize failed ${e.message}")
                        return@withContext -1L  // better luck next time
                    }
                }
            }
            // they didn't tell us the size, but we don't want to keep querying on it
            size_ = if (size_ <= 0) CHECKED_ON_SIZE_BUT_UNKNOWN.toLong() else size_
            if (persist) upsert(this@Episode) { it.size = size_ }
            else size = size_
            size_
        }
    }

    fun getClipFile(clipname: String): UnifiedFile {
        return clipsDir / "recorded_${id}_$clipname"
    }

    fun isSizeSetUnknown(): Boolean = (size == CHECKED_ON_SIZE_BUT_UNKNOWN.toLong())

    fun titleOrIdv(): String = title ?: identifyingValue ?: "No title"

    /**
     * This method should be called every time playback starts on this object.
     * Position held by this EpisodeMedia should be set accurately before a call to this method is made.
     */
    fun setPlaybackStart() {
        Logd(TAG) { "setPlaybackStart ${nowInMillis()} timeSpent: $timeSpent" }
        startPosition = max(position, 0)
        playedDurationWhenStarted = playedDuration
        timeSpentOnStart = timeSpent
        startTime = nowInMillis()
    }

    suspend fun fetchCaption(index: Int) {
        if (index < 0 || index >= transcriptMetas.size) return
        val trans = transcriptMetas[index]
        if (trans.url.isNullOrBlank()) return
        Logd(TAG) { "fetchCaption url: ${trans.url}" }
        val text = try {
            documentKtor.get(trans.url!!) {
                userAgent(BROWSER_USER_AGENT)
                expectSuccess = true
            }.bodyAsText()
        } catch (e: Exception) {
            Loge(TAG, e, "Failed to fetch transcript: ${trans.url}")
            null
        } ?: return
        Logd(TAG) { "fetchCaption trans.type: ${trans.type}" }
        upsert(this) {
            it.transcript = null
            it.captionCues = realmListOf()
            it.transcriptIndex = index
            when (trans.type?.lowercase()) {
                "text/vtt" -> it.captionCues = parseWebVtt(text).toRealmList()
                "application/x-subrip", "text/srt", "application/srt" -> it.captionCues = parseSrt(text).toRealmList()
                "text/html" -> it.captionCues = parseHTMLCaptions(text).toRealmList()
                "application/json" -> it.captionCues = parseJsonCaptions(text).toRealmList()
                "text/plain" -> it.captionCues = parseTextCaptions(text).toRealmList()
                "application/ttml+xml" -> it.captionCues = parseTTMLCaptions(text).toRealmList()
                else -> it.transcript = text
            }
        }
    }

    fun joinCaptions(): String {
        return buildString {
            for (t in captionCues) {
                if (isNotEmpty()) append('\n')
                append(durationStringAdapt(t.startMs.toInt()))
                append("| ")
                append(t.speaker)
                append(": ")
                append(t.text)
            }
        }
    }

    fun getCaptionStartPos(): Int = transcriptStartPos.takeIf { it>0 }?: feed?.transcriptStartPos ?: 0

    fun captionIndexAt(positionMs: Long, actIndex: Int): Int {
        val cues = captionCues
        fun binarySearch(positionMs: Long): Int {
            var low = 0
            var high = cues.lastIndex
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (cues[mid].startMs <= positionMs) low = mid + 1
                else high = mid - 1
            }
            return high
        }
        if (cues.isEmpty()) return -1
        if (actIndex in cues.indices && positionMs >= cues[actIndex].startMs) {
            var index = actIndex
            while (index + 1 < cues.size && positionMs >= cues[index + 1].startMs) index++
            return index
        }
        return binarySearch(positionMs)
    }

    fun setChapters(chapters_: List<Chapter>) {
        for (c in chapters_) Logd(TAG) { "setChapters chapter: ${c.title}" }
        chapters.clear()
        chapters.addAll(chapters_)
        chaptersLoaded = true
    }

    fun chapterIndexAt(position: Int): Int {
        if (chapters.isEmpty()) return -1
        for (i in chapters.indices) if (chapters[i].start > position) return i - 1
        return chapters.size - 1
    }

    fun addImage(img: Image) {
        if (images.none { it.href == img.href }) images.add(img)
    }

    fun suitableForDownload(): Boolean = !downloadUrl.isNullOrEmpty() && !isDownloaded() && feed?.isLocal != true

    //    fun checkEmbeddedPicture(persist: Boolean = true) {
//        if (!localFileAvailable()) hasEmbeddedPicture = false
//        else {
//            var retriever: FFmpegMediaMetadataRetriever? = null
//            try {
//                retriever = FFmpegMediaMetadataRetriever()
//                retriever.setDataSource(fileUrl?.toSafeUri().toString())
//                hasEmbeddedPicture = (retriever.embeddedPicture != null)
//            } catch (e: Exception) { Logs(TAG, e, "checkEmbeddedPicture failed.") } finally { retriever?.release() }
//        }
//        if (persist) upsertBlk(this) {}
//    }

    fun checkEmbeddedPicture(persist: Boolean = true) {
        if (fileUrl.isNullOrBlank()) hasEmbeddedPicture = false
        else {
            // TODO: what to do with this
//            try {
//                MediaMetadataRetrieverCompat().use { mmr ->
//                    mmr.setDataSource(getAppContext(), Uri.parse(fileUrl))
//                    val image = mmr.embeddedPicture
//                    hasEmbeddedPicture = image != null
//                }
//            } catch (e: Exception) {
//                Logs(TAG, e)
//                hasEmbeddedPicture = false
//            }
        }
        // TODO
//        if (persist && episode != null) upsertBlk(episode!!) {}
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Episode

        if (id != other.id) return false
        if (pubDate != other.pubDate) return false
        if (trackNumber != other.trackNumber) return false
        if (feedId != other.feedId) return false
        if (images.size != other.images.size) return false
        if (accessibility != other.accessibility) return false
        if (playState != other.playState) return false
        if (playStateSetTime != other.playStateSetTime) return false
        if (isAutoDownloadEnabled != other.isAutoDownloadEnabled) return false
        if (chaptersLoaded != other.chaptersLoaded) return false
        if (rating != other.rating) return false
        if (ratingTime != other.ratingTime) return false
        if (viewCount != other.viewCount) return false
        if (likeCount != other.likeCount) return false
        if (commentTime != other.commentTime) return false
        if (downloadTime != other.downloadTime) return false
        if (duration != other.duration) return false
        if (position != other.position) return false
        if (lastPlayedTime != other.lastPlayedTime) return false
        if (startPosition != other.startPosition) return false
        if (playedDurationWhenStarted != other.playedDurationWhenStarted) return false
        if (playedDuration != other.playedDuration) return false
        if (timeSpentOnStart != other.timeSpentOnStart) return false
        if (startTime != other.startTime) return false
        if (timeSpent != other.timeSpent) return false
        if (size != other.size) return false
        if (playbackCompletionTime != other.playbackCompletionTime) return false
        if (hasEmbeddedPicture != other.hasEmbeddedPicture) return false
        if (forceVideo != other.forceVideo) return false
        if (repeatTime != other.repeatTime) return false
        if (identifier != other.identifier) return false
        if (title != other.title) return false
        if (parentTitle != other.parentTitle) return false
        if (related.size != other.related.size) return false
        if (tags.size != other.tags.size) return false
        if (clips.size != other.clips.size) return false
        if (marks != other.marks) return false
        if (chapters.size != other.chapters.size) return false
        if (transcript?.length != other.transcript?.length) return false
        if (captionCues.size != other.captionCues.size) return false
        if (transcriptIndex != other.transcriptIndex) return false
        if (transcriptStartPos != other.transcriptStartPos) return false
        if (transcriptMetas.size != other.transcriptMetas.size) return false
        if (comment != other.comment) return false
        if (todos != other.todos) return false
        if (fileUrl != other.fileUrl) return false
        if (mimeType != other.mimeType) return false
        if (origFeedTitle != other.origFeedTitle) return false
        return true
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + pubDate.hashCode()
        result = 31 * result + trackNumber.hashCode()
        result = 31 * result + feedId.hashCode()
        result = 31 * result + images.size
        result = 31 * result + playState
        result = 31 * result + accessibility
        result = 31 * result + playStateSetTime.hashCode()
        result = 31 * result + isAutoDownloadEnabled.hashCode()
        result = 31 * result + chaptersLoaded.hashCode()
        result = 31 * result + rating
        result = 31 * result + ratingTime.hashCode()
        result = 31 * result + viewCount
        result = 31 * result + likeCount
        result = 31 * result + commentTime.hashCode()
        result = 31 * result + downloadTime.hashCode()
        result = 31 * result + duration
        result = 31 * result + position
        result = 31 * result + lastPlayedTime.hashCode()
        result = 31 * result + startPosition
        result = 31 * result + playedDurationWhenStarted
        result = 31 * result + playedDuration
        result = 31 * result + timeSpentOnStart.hashCode()
        result = 31 * result + startTime.hashCode()
        result = 31 * result + timeSpent.hashCode()
        result = 31 * result + size.hashCode()
        result = 31 * result + playbackCompletionTime.hashCode()
        result = 31 * result + hasEmbeddedPicture.hashCode()
        result = 31 * result + forceVideo.hashCode()
        result = 31 * result + repeatTime.hashCode()
        result = 31 * result + identifier.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + parentTitle.hashCode()
        result = 31 * result + chapters.size
        result = 31 * result + transcriptIndex
        result = 31 * result + transcriptStartPos
        result = 31 * result + transcriptMetas.size
        result = 31 * result + captionCues.size
        result = 31 * result + transcript.hashCode()
        result = 31 * result + related.size
        result = 31 * result + tags.size
        result = 31 * result + clips.size
        result = 31 * result + marks.hashCode()
        result = 31 * result + comment.hashCode()
        result = 31 * result + todos.hashCode()
        result = 31 * result + fileUrl.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + origFeedTitle.hashCode()
        return result
    }

    companion object {
        const val INVALID_TIME: Int = -1

        /**
         * Indicates we've checked on the size of the item via the network
         * and got an invalid response. Using Integer.MIN_VALUE because
         * 1) we'll still check on it in case it gets downloaded (it's <= 0)
         * 2) By default all EpisodeMedia have a size of 0 if we don't know it,
         * so this won't conflict with existing practice.
         */
        private const val CHECKED_ON_SIZE_BUT_UNKNOWN = Int.MIN_VALUE
    }
}

@Serializable
data class EpisodeDTO(
    val id: Long,
    val feedId: Long? = null,
    val downloadUrl: String? = null,
    val mimeType: String? = "",

    val title: String? = null,
    val shortDescription: String? = null,
    val description: String? = null,
    val link: String? = null,
    val pubDate: Long = 0,
    val imageUrl: String? = null,

    var captionCues: List<CaptionCueDTO> = listOf(),

    var chapters: List<ChapterDTO> = listOf(),

    val duration: Int = 0,
    val position: Int = 0,

    val playedDuration: Int = 0,
    val timeSpent: Long = 0,
    val playbackCompletionTime: Long = 0,

    val viewCount: Int = 0,

    val playState: Int = EpisodeState.UNSPECIFIED.code,
    val playStateSetTime: Long = 0L,
    val isAutoDownloadEnabled: Boolean = true,

    val tags: Set<String> = setOf(),
    val marks: List<MarkDTO> = listOf(),
    val clips: Set<String> = setOf(),
    val todos: List<TodoDTO> = listOf(),

    val rating: Int = Rating.UNRATED.code,
    val ratingTime: Long = 0L,

    val comment: String = "",
    val commentTime: Long = 0L,

    val lastPlayedTime: Long = 0,
    val repeatTime: Long = 0L,

    var accessibility: Int = 0
)

fun Episode.toDTO() = EpisodeDTO(
    id = this.id,
    feedId = this.feedId,
    downloadUrl = this.downloadUrl,
    mimeType = this.mimeType,
    title = this.title,
    shortDescription = this.shortDescription,
    description = this.description,
    link = this.link,
    pubDate = this.pubDate,
    imageUrl = this.images.firstOrNull()?.href,

    captionCues = this.captionCues.map { it.toDTO() },
    chapters = this.chapters.map { it.toDTO() },

    duration = this.duration,
    position = this.position,

    playedDuration = this.playedDuration,
    timeSpent = this.timeSpent,
    playbackCompletionTime = this.playbackCompletionTime,

    viewCount = this.viewCount,
    playState = this.playState,
    playStateSetTime = this.playStateSetTime,
    isAutoDownloadEnabled = this.isAutoDownloadEnabled,

    tags = this.tags.toSet(),
    marks = this.marks.map { it.toDTO() },
    clips = this.clips.toSet(),
    todos = this.todos.map { it.toDTO() },

    rating = this.rating,
    ratingTime = this.ratingTime,
    comment = this.comment,
    commentTime = this.commentTime,
    lastPlayedTime = this.lastPlayedTime,
    repeatTime = this.repeatTime,

    accessibility = this.accessibility
)

fun Episode.toBasicDTO() = EpisodeDTO(
    id = this.id,
    downloadUrl = this.downloadUrl,
    mimeType = this.mimeType,
    title = this.title,
    shortDescription = this.shortDescription,
    description = this.description,
    link = this.link,
    pubDate = this.pubDate,
    imageUrl = this.images.firstOrNull()?.href,

    captionCues = this.captionCues.map { it.toDTO() },
    chapters = this.chapters.map { it.toDTO() },

    duration = this.duration,
    viewCount = this.viewCount,

    tags = this.tags.toSet(),
    marks = this.marks.map { it.toDTO() },
    clips = this.clips.toSet(),
    todos = this.todos.map { it.toDTO() },

    rating = this.rating,
    ratingTime = this.ratingTime,
    comment = this.comment,
    commentTime = this.commentTime,

    accessibility = this.accessibility
)

fun EpisodeDTO.toEpisodePersist(): Episode = Episode().apply {
    val dto = this@toEpisodePersist
    id = dto.id
    val e = episodeById(id) ?: this

    return upsertBlk(e) {
        if (it.feedId == null) it.feedId = dto.feedId
        if (it.downloadUrl == null) it.downloadUrl = dto.downloadUrl
        if (it.mimeType.isNullOrBlank()) it.mimeType = dto.mimeType
        if (it.title == null) it.title = dto.title
        if (it.shortDescription == null) it.shortDescription = dto.shortDescription
        if (it.description == null) it.description = dto.description
        if (it.link == null) it.link = dto.link
        if (it.pubDate == 0L) it.pubDate = dto.pubDate
        if (it.images.isEmpty() && !dto.imageUrl.isNullOrBlank()) it.addImage(Image(dto.imageUrl))

        it.captionCues = dto.captionCues.map {c-> c.toCaptionCue() }.toRealmList()
        it.chapters = dto.chapters.map {c-> c.toChapter() }.toRealmList()

        if (it.duration == 0) it.duration = dto.duration

        it.position = dto.position
        it.playedDuration = dto.playedDuration
        it.timeSpent = dto.timeSpent
        it.playbackCompletionTime = dto.playbackCompletionTime

        it.viewCount = dto.viewCount
        it.setPlayState(EpisodeState.fromCode(dto.playState), setTime = dto.playStateSetTime)
        it.isAutoDownloadEnabled = dto.isAutoDownloadEnabled

        it.tags = dto.tags.toRealmSet()
        it.marks.clear()
        it.marks.addAll(dto.marks.map { m-> m.toMark() })
        it.clips = dto.clips.toRealmSet()
        it.todos.clear()
        it.todos.addAll(dto.todos.map { td -> td.toTodo() })

        if (dto.ratingTime > 0L || dto.rating > Rating.UNRATED.code) it.setRating(Rating.fromCode(dto.rating), setTime = dto.ratingTime)
        if (dto.commentTime > 0L || dto.comment.isNotBlank()) it.addComment(dto.comment, addition = false, setTime = dto.commentTime)
        it.lastPlayedTime = dto.lastPlayedTime
        it.repeatTime = dto.repeatTime

        it.accessibility = dto.accessibility
    }
}

fun EpisodeDTO.toEpisode(): Episode = Episode().apply {
    val dto = this@toEpisode
    id = dto.id

    if (feedId == null) feedId = dto.feedId
    if (downloadUrl == null) downloadUrl = dto.downloadUrl
    if (mimeType.isNullOrBlank()) mimeType = dto.mimeType
    if (title == null) title = dto.title
    if (shortDescription == null) shortDescription = dto.shortDescription
    if (description == null) description = dto.description
    if (link == null) link = dto.link
    if (pubDate == 0L) pubDate = dto.pubDate
    if (images.isEmpty() && !dto.imageUrl.isNullOrBlank()) addImage(Image(dto.imageUrl))

    chapters = dto.chapters.map {c-> c.toChapter() }.toRealmList()

    if (duration == 0) duration = dto.duration

    position = dto.position
    playedDuration = dto.playedDuration
    timeSpent = dto.timeSpent
    playbackCompletionTime = dto.playbackCompletionTime

    viewCount = dto.viewCount
    setPlayState(EpisodeState.fromCode(dto.playState), setTime = dto.playStateSetTime)
    isAutoDownloadEnabled = dto.isAutoDownloadEnabled

    tags = dto.tags.toRealmSet()
    marks.clear()
    marks.addAll(dto.marks.map { it.toMark() })
    clips = dto.clips.toRealmSet()
    todos.clear()
    todos.addAll(dto.todos.map { td -> td.toTodo() })

    if (dto.ratingTime > 0L || dto.rating > Rating.UNRATED.code) setRating(Rating.fromCode(dto.rating), setTime = dto.ratingTime)
    if (dto.commentTime > 0L || dto.comment.isNotBlank()) addComment(dto.comment, addition = false, setTime = dto.commentTime)
    lastPlayedTime = dto.lastPlayedTime
    repeatTime = dto.repeatTime

    accessibility = dto.accessibility
}

fun EpisodeIPC.toEpisode(): Episode {
    val episode = Episode()
    episode.feedId = this.feedId
    episode.title = this.title
    episode.fileUrl = this.fileUrl
    episode.link = this.link
    episode.downloadUrl = this.downloadUrl
    episode.description = this.description
    if (!this.imageUrl.isNullOrBlank()) episode.addImage(Image(this.imageUrl!!))
    episode.pubDate = this.pubDate
    episode.size = this.size
    episode.pubDate = this.pubDate
    episode.viewCount = this.viewCount
    episode.likeCount = this.likeCount
    episode.mimeType = this.mimeType
    episode.duration = this.duration
    episode.chapters = this.chapters.map { it.toChapter() }.toRealmList()
    episode.accessibility = this.accessibility
    return episode
}

fun Episode.toIPC(): EpisodeIPC {
    val episode = EpisodeIPC()
    episode.feedId = this.feedId
    episode.title = this.title
    episode.fileUrl = this.fileUrl
    episode.link = this.link
    episode.downloadUrl = this.downloadUrl
    episode.description = this.description
    episode.imageUrl = this.images.firstOrNull()?.href
    episode.pubDate = this.pubDate
    episode.size = this.size
    episode.pubDate = this.pubDate
    episode.viewCount = this.viewCount
    episode.likeCount = this.likeCount
    episode.mimeType = this.mimeType
    episode.duration = this.duration
    return episode
}

@Serializable
data class WidgetEpisode(
    val id: Long,
    val t: String?,
    val pd: Long,
    val s: Int,
    val du: Int,
    val r: Int
)

fun Episode.toWidget() = WidgetEpisode(
    id = this.id,
    t = this.title?.takeCodePoints(40),
    pd = this.pubDate,
    s = this.playState,
    du = this.duration,
    r = this.rating
)

fun WidgetEpisode.findEpisode() = realm.query(Episode::class).query("id = ${this.id}").first().find()

private val VTT_TIMING = Regex("""^\s*(\d+):(\d{2}):(\d{2})\.(\d{3})\s*-->\s*(\d+):(\d{2}):(\d{2})\.(\d{3})(?:\s+.*)?$""")
private val VTT_TIMING_SHORT = Regex("""^\s*(\d{2}):(\d{2})\.(\d{3})\s*-->\s*(\d{2}):(\d{2})\.(\d{3})(?:\s+.*)?$""")
private val VTT_SPEAKER = Regex("""<v(?:\s+([^>]*))?>""")

fun parseWebVtt(input: String): List<CaptionCue> {
    fun isNotControlBlock(line: String): Boolean = !line.startsWith("NOTE") && !line.startsWith("STYLE") && !line.startsWith("REGION")
    fun parseVttTiming(line: String): Pair<Long, Long>? {
        VTT_TIMING.matchEntire(line)?.let { m ->
            val start = hmsToMs( m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4] )
            val end = hmsToMs( m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8] )
            return start to end
        }
        VTT_TIMING_SHORT.matchEntire(line)?.let { m ->
            val start = msToMs( m.groupValues[1], m.groupValues[2], m.groupValues[3] )
            val end = msToMs( m.groupValues[4], m.groupValues[5], m.groupValues[6] )
            return start to end
        }
        return null
    }

    val lines = input.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val cues = mutableListOf<CaptionCue>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i].trim()
        if (line.isEmpty() || line == "WEBVTT" || line.startsWith("NOTE") || line.startsWith("STYLE") || line.startsWith("REGION")) {
            i++
            continue
        }
        //        Logd(TAG) { "parseWebVtt $i $line" }
        val timingLine: String
        when {
            line.contains("-->") -> timingLine = line
            i + 1 < lines.size && lines[i + 1].contains("-->") -> {
                i++
                timingLine = lines[i].trim()
            }
            else -> {
                i++
                continue
            }
        }
        val timing = parseVttTiming(timingLine)
        //        Logd(TAG) { "parseWebVtt $i ${timing?.first}" }
        if (timing == null) {
            i++
            continue
        }
        val [startMs, endMs] = timing
        i++
        val rawText = buildString {
            while (i < lines.size && lines[i].isNotEmpty()) {
                if (isNotControlBlock(lines[i])) {
                    if (isNotEmpty()) append('\n')
                    append(lines[i])
                }
                i++
            }
        }.trim()
        if (rawText.isNotEmpty() && endMs > startMs) {
            val speaker = VTT_SPEAKER.find(rawText)?.groupValues?.getOrNull(1)?.trim()
            val text = rawText.replace(VTT_SPEAKER, "").trim()
            if (text.isNotEmpty()) cues += CaptionCue(startMs = startMs, endMs = endMs, text = text, speaker = speaker ?: "")
        }
        i++
    }
    return cues.sortedBy { it.startMs }
}

private fun hmsToMs(hours: String, minutes: String, seconds: String, millis: String ): Long = hours.toLong() * 3_600_000 + minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + millis.toLong()

private fun msToMs(minutes: String, seconds: String, millis: String ): Long = minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + millis.toLong()

private val SRT_TIMING = Regex("""^\s*(\d{2}):(\d{2}):(\d{2})[,\.](\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2})[,\.](\d{3})(?:\s+.*)?$""")
private val SRT_SPEAKER = Regex("""^([^:\r\n]+):\s*""")

fun parseSrt(input: String): List<CaptionCue> {
    val lines = input.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val cues = mutableListOf<CaptionCue>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i].trim()
        //        Logd(TAG) { "parseSrt line: $line" }
        if (line.isEmpty() || line.toIntOrNull() != null) {
            i++
            continue
        }
        val match = SRT_TIMING.matchEntire(line)
        if (match == null) {
            i++
            continue
        }
        val startMs = hmsToMs(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
        val endMs = hmsToMs(match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8])
        i++
        val text = buildString {
            while (i < lines.size && lines[i].isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(lines[i])
                i++
            }
        }.trim()
        if (text.isNotEmpty() && endMs > startMs) {
            val speakerMatch = SRT_SPEAKER.find(text)
            val speaker = speakerMatch?.groupValues?.get(1)?.trim() ?:""
            val cleanText = if (speakerMatch != null) text.removeRange(speakerMatch.range).trim() else text
            if (cleanText.isNotEmpty()) cues += CaptionCue(startMs = startMs, endMs = endMs, text = cleanText, speaker = speaker)
        }
        i++
    }
    return cues.sortedBy { it.startMs }
}

fun parseHTMLCaptions(html: String, durationMs: Long = 0L): List<CaptionCue> {
    fun parseTimestampMs(value: String): Long? {
        val parts = value.trim().split(':')
        return try {
            when (parts.size) {
                2 -> {
                    val minutes = parts[0].toLong()
                    val seconds = parts[1].toDouble()
                    ((minutes * 60 + seconds) * 1000).toLong()
                }
                3 -> {
                    val hours = parts[0].toLong()
                    val minutes = parts[1].toLong()
                    val seconds = parts[2].toDouble()
                    ((hours * 3600 + minutes * 60 + seconds) * 1000).toLong()
                }
                else -> null
            }
        } catch (_: NumberFormatException) { null }
    }

    val document = Ksoup.parse(html)
    val cues = mutableListOf<CaptionCue>()
    var speaker = ""
    var startMs: Long? = null
    for (element in document.body().children()) {
        when (element.tagName().lowercase()) {
            "cite" -> speaker = element.text().trim()
            "time" -> startMs = parseTimestampMs(element.text())
            "p" -> {
                val start = startMs ?: continue
                val text = element.text().trim()
                if (text.isNotEmpty()) {
                    cues += CaptionCue().apply {
                        this.startMs = start
                        this.speaker = speaker
                        this.text = text
                    }
                }
                speaker = ""
                startMs = null
            }
        }
    }
    cues.sortBy { it.startMs }
    cues.forEachIndexed { index, cue -> cue.endMs = cues.getOrNull(index + 1)?.startMs ?: durationMs }
    return cues
}

@Serializable
private data class TranscriptJson(
    val version: String? = null,
    val segments: List<TranscriptJsonSegment> = emptyList(),
)

@Serializable
private data class TranscriptJsonSegment(
    val speaker: String? = null,
    val startTime: Double,
    val endTime: Double? = null,
    val body: String = "",
)

private const val MAX_CUE_DURATION_MS = 8_000L
private const val MAX_CUE_CHARS = 400
private const val MAX_GAP_MS = 1_000L

fun parseJsonCaptions(json: String): List<CaptionCue> {
    val transcript = Json.decodeFromString<TranscriptJson>(json)
    val cues = mutableListOf<CaptionCue>()
    var current: CaptionCue? = null
    for ([speaker1, startTime, endTime, body] in transcript.segments) {
        val startMs = (startTime * 1000).toLong()
        val endMs = ((endTime ?: startTime) * 1000).toLong()
        val speaker = speaker1.orEmpty()
        val text = body.trim()
        if (text.isEmpty()) continue

        val cue = current
        if (cue == null) {
            current = CaptionCue().apply {
                this.startMs = startMs
                this.endMs = endMs
                this.speaker = speaker
                this.text = text
            }
            continue
        }

        val gap = startMs - cue.endMs
        val combinedLength = cue.text.length + 1 + text.length
        val duration = endMs - cue.startMs
        val canMerge = cue.speaker == speaker && gap <= MAX_GAP_MS && duration <= MAX_CUE_DURATION_MS && combinedLength <= MAX_CUE_CHARS
        if (canMerge) {
            cue.text += " $text"
            cue.endMs = endMs
        } else {
            cues += cue
            current = CaptionCue().apply {
                this.startMs = startMs
                this.endMs = endMs
                this.speaker = speaker
                this.text = text
            }
        }
    }
    current?.let(cues::add)
    return cues.sortedBy { it.startMs }
}

fun parseTextCaptions(text: String, durationMs: Long = 0L): List<CaptionCue> {
    val timestampRegex = Regex("""(?m)^\s*(\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d+)?)\s*$""")
    val matches = timestampRegex.findAll(text).toList()
    if (matches.isEmpty()) return emptyList()
    fun parseTimestampMs(value: String): Long? {
        val parts = value.replace(',', '.').split(':')
        return try {
            when (parts.size) {
                2 -> ((parts[0].toLong() * 60 + parts[1].toDouble()) * 1000).toLong()
                3 -> ((parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toDouble()) * 1000).toLong()
                else -> null
            }
        } catch (_: NumberFormatException) { null }
    }

    val cues = mutableListOf<CaptionCue>()
    matches.forEachIndexed { index, match ->
        val startMs = parseTimestampMs(match.groupValues[1]) ?: return@forEachIndexed
        val contentStart = match.range.last + 1
        val contentEnd = matches.getOrNull(index + 1)?.range?.first ?: text.length
        val content = text.substring(contentStart, contentEnd).trim()
        if (content.isEmpty()) return@forEachIndexed
        val speakerMatch = Regex("""^([^:\r\n]+):\s*(.*)$""", RegexOption.DOT_MATCHES_ALL).matchEntire(content)
        val speaker: String
        val captionText: String
        if (speakerMatch != null) {
            speaker = speakerMatch.groupValues[1].trim()
            captionText = speakerMatch.groupValues[2].trim()
        } else {
            speaker = ""
            captionText = content
        }
        if (captionText.isEmpty()) return@forEachIndexed
        cues += CaptionCue().apply {
            this.startMs = startMs
            this.endMs = durationMs
            this.speaker = speaker
            this.text = captionText
        }
    }
    cues.sortBy { it.startMs }
    cues.forEachIndexed { index, cue -> if (index + 1 < cues.size) cue.endMs = cues[index + 1].startMs }
    return cues
}

fun parseTTMLCaptions(xml: String): List<CaptionCue> {
    fun parseTimestampMs(value: String): Long? {
        val parts = value.trim().split(':')
        return try {
            when (parts.size) {
                2 -> ((parts[0].toLong() * 60 + parts[1].toDouble()) * 1000).toLong()
                3 -> ((parts[0].toLong() * 3600 + parts[1].toLong() * 60 + parts[2].toDouble()) * 1000).toLong()
                else -> null
            }
        } catch (_: NumberFormatException) { null }
    }

    val document = Ksoup.parse(xml, parser = Parser.xmlParser())
    val cues = document.select("p").mapNotNull { p ->
        val startMs = p.attr("begin").let(::parseTimestampMs) ?: return@mapNotNull null
        val endMs = p.attr("end").let(::parseTimestampMs) ?: return@mapNotNull null
        val text = p.text().trim()
        if (text.isEmpty()) return@mapNotNull null
        Logd(TAG) { "parseTTMLCaptions $startMs $text" }
        CaptionCue().apply {
            this.startMs = startMs
            this.endMs = endMs
            this.text = text
        }
    }
    if (cues.isEmpty()) return emptyList()

    val result = mutableListOf<CaptionCue>()
    var current = cues.first()
    fun endsSentence(text: String): Boolean = text.trimEnd().lastOrNull() in setOf('.', '!', '?', '…')
    for (next in cues.drop(1)) {
        val gap = next.startMs - current.endMs
        val duration = next.endMs - current.startMs
        val combinedLength = current.text.length + 1 + next.text.length
        val shouldBreak = gap > MAX_GAP_MS || duration > MAX_CUE_DURATION_MS || combinedLength > MAX_CUE_CHARS || endsSentence(current.text)
        if (shouldBreak) {
            result += current
            current = next
        } else {
            current.text = "${current.text.trim()} ${next.text.trim()}"
            current.endMs = next.endMs
        }
    }
    result += current
    return result.sortedBy { it.startMs }
}

// TODO: use this to sort
fun MutableList<CaptionCue>.sortedCues(): List<CaptionCue> {
    val cs = sortedBy { it.startMs }
    //    for (i in cs.indices) {
    //        cs[i].index = i
    //    }
    return cs
}