package ac.mdiq.podcini.sourcing.feed

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.getAppContext
import ac.mdiq.podcini.R
import ac.mdiq.podcini.automation.AutoDownloadAlgorithm
import ac.mdiq.podcini.automation.AutoEnqueueAlgorithm
import ac.mdiq.podcini.config.CHANNEL_ID
import ac.mdiq.podcini.config.NotificationIds
import ac.mdiq.podcini.shared.EpisodeIPC
import ac.mdiq.podcini.shared.getEntityId
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.sourcing.EPISODE_BATCH_SIZE
import ac.mdiq.podcini.sourcing.SourceGatewayClient
import ac.mdiq.podcini.sourcing.download.DownloadError
import ac.mdiq.podcini.sourcing.download.DownloadRequest
import ac.mdiq.podcini.sourcing.download.Downloader
import ac.mdiq.podcini.sourcing.feed.PodcastHandler.FeedHandlerResult
import ac.mdiq.podcini.sourcing.feedTypeOf
import ac.mdiq.podcini.sourcing.searcher.AppleMediaSearcher
import ac.mdiq.podcini.sourcing.sourceClients
import ac.mdiq.podcini.sourcing.typeClientMap
import ac.mdiq.podcini.storage.database.addNewFeed
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.canCheckMediaSize
import ac.mdiq.podcini.storage.database.compileLanguages
import ac.mdiq.podcini.storage.database.compileTags
import ac.mdiq.podcini.storage.database.eraseEpisodes
import ac.mdiq.podcini.storage.database.feedByIdentityOrID
import ac.mdiq.podcini.storage.database.getEpisodes
import ac.mdiq.podcini.storage.database.getFeedList
import ac.mdiq.podcini.storage.database.guessDuplicates
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.sumup
import ac.mdiq.podcini.storage.database.trimEpisodes
import ac.mdiq.podcini.storage.database.unmanaged
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.DownloadResult
import ac.mdiq.podcini.storage.model.DownloadResult.Companion.logDownloadResult
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.Feed.Companion.EPISODES_LIMIT
import ac.mdiq.podcini.storage.model.Image
import ac.mdiq.podcini.storage.model.toEpisode
import ac.mdiq.podcini.storage.model.toFeed
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder.Companion.reorderWith
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.FeedType
import ac.mdiq.podcini.storage.specs.MediaType
import ac.mdiq.podcini.storage.specs.VolumeAdaptionSetting
import ac.mdiq.podcini.storage.utils.toUF
import ac.mdiq.podcini.sync.SynchronizationSettings.isSyncProviderConnected
import ac.mdiq.podcini.sync.queue.SynchronizationQueueSink.enqueueSyncEpisodeDuration
import ac.mdiq.podcini.ui.compose.confirm
import ac.mdiq.podcini.ui.compose.feedOperationText
import ac.mdiq.podcini.utils.LogFor
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.Logm
import ac.mdiq.podcini.utils.Logs
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.NetworkUtils.isFeedRefreshAllowed
import ac.mdiq.podcini.utils.NetworkUtils.mobileAllowFeedRefresh
import ac.mdiq.podcini.utils.NetworkUtils.networkMonitor
import android.Manifest
import android.app.Notification
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.xilinjia.krdb.ext.toRealmSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import org.xml.sax.SAXException
import javax.xml.parsers.ParserConfigurationException
import kotlin.collections.get

class Updater(val feeds: List<Feed>, val fullUpdate: Boolean = false, val doItAnyway: Boolean = false, val removeUnlisted: Boolean = false) {
    private val context = getAppContext()
    private val notificationManager = NotificationManagerCompat.from(context)

    private var feedsToUpdate: MutableList<Feed> = mutableListOf()
    private val feedsToOnlyDownload: MutableList<Feed> = mutableListOf()
    private val feedsToOnlyEnqueue: MutableList<Feed> = mutableListOf()

    var force = false

    private suspend fun onFail(feed: Feed, details: String, reason: DownloadError = DownloadError.ERROR_MISC) {
        LogFor(TAG, feed, false, details, reason = reason)
        upsert(feed) { it.lastUpdateFailed = true }
    }

    suspend fun start() {
        Logd(TAG) { "start doItAnyway: $doItAnyway feeds: ${feeds.size}" }
        prepare()
        val allLocalFeeds = run {
            for (f in feeds) {
                if (!f.isLocal) {
                    Logd(TAG) { "start feed is not local: ${f.title}" }
                    return@run false
                }
            }
            true
        }
        Logd(TAG) { "start allLocalFeeds: $allLocalFeeds" }
        when {
            allLocalFeeds -> refresh()
            !networkMonitor.isConnected -> Logm(TAG, context.getString(R.string.download_error_no_connection))
            isFeedRefreshAllowed -> refresh()
            else -> {
                confirm(title = context.getString(R.string.feed_refresh_title),
                    message = context.getString(if (networkMonitor.isNetworkRestricted && networkMonitor.isVpnOverWifi) R.string.confirm_mobile_feed_refresh_dialog_message_vpn else R.string.confirm_mobile_feed_refresh_dialog_message),
                    confirmRes = R.string.confirm_mobile_streaming_button_once,
                    cancelRes = R.string.no,
                    neutralRes = R.string.confirm_mobile_streaming_button_always,
                    onConfirm = { appIOScope.launch { refresh() }  },
                    onNeutral = {
                        mobileAllowFeedRefresh = true
                        appIOScope.launch { refresh() }
                    })
            }
        }
    }

    suspend fun prepare() {
        withContext(Dispatchers.Main) { feedOperationText = context.getString(R.string.preparing) }
        Logd(TAG) { "prepare feeds: ${feeds.size}" }
        if (feeds.isEmpty()) {
            val feedIds = appAttribsFlow!!.value.feedIdsToRefresh
            if (feedIds.isNotEmpty()) {
                Logt(TAG, "prepare Partial refresh of ${feedIds.size} feeds")
                feedsToUpdate = realm.query(Feed::class, "id IN $0", feedIds).find().filter { it.inNormalVolume }.toMutableList()
            } else feedsToUpdate = getFeedList("keepUpdated == true").filter { it.inNormalVolume }.toMutableList()
        } else {
            feedsToUpdate = feeds.filter { it.inNormalVolume }.toMutableList()
            force = true
        }
        Logd(TAG) { "prepare feedsToUpdate: ${feedsToUpdate.size}" }
        if (!doItAnyway) {
            val itr = feedsToUpdate.iterator()
            while (itr.hasNext()) {
                val feed = itr.next()
                if (!feed.keepUpdated) {
                    LogFor(TAG, feed, true, "feed set not to update, igored.", toastAnyway = true)
                    if (feed.autoEnqueue) feedsToOnlyEnqueue.add(feed)
                    else if (feed.autoDownload) feedsToOnlyDownload.add(feed)
                    itr.remove()
                }
            }
        }
    }

    suspend fun refresh() {
        Logd(TAG) { "refresh feedsToUpdate: ${feedsToUpdate.size}" }
        withContext(Dispatchers.Main) { feedOperationText = context.getString(R.string.refreshing) }
        if (Build.VERSION.SDK_INT >= 33 && ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Loge(TAG, "refresh: require POST_NOTIFICATIONS permission")
            return
        }
        val titles = feedsToUpdate.map { it.title ?: "No title" }.toMutableList()
        val feedIdsToRefresh = feedsToUpdate.map { it.id }.toMutableList()
        var i = 0
        while (i < feedsToUpdate.size) {
            notificationManager.notify(NotificationIds.updating_feeds, createNotification(titles))
            val feed = unmanaged(feedsToUpdate[i++])
            try {
                Logd(TAG) { "refresh updating local feed? ${feed.isLocal} ${feed.title}" }
                when {
                    feed.isLocal -> updateLocalFeed(feed, null)
                    else -> updateFeed(feed)
                }
            } catch (e: Exception) { onFail(feed, "refresh: update failed ${feed.title} ${e.message}") }
            titles.removeAt(0)
            feedIdsToRefresh.removeAt(0)
            upsert(appAttribsFlow!!.value) { it.feedIdsToRefresh = feedIdsToRefresh.toRealmSet() }
        }
        // TODO: not sure these need to be here
        compileLanguages()
        compileTags()

        notificationManager.cancel(NotificationIds.updating_feeds)
        withContext(Dispatchers.Main) { feedOperationText = context.getString(R.string.post_refreshing) }

        try {
            if (feedsToOnlyEnqueue.isNotEmpty()) feedsToUpdate.addAll(feedsToOnlyEnqueue)
            if (feedsToOnlyDownload.isNotEmpty()) feedsToUpdate.addAll(feedsToOnlyDownload)
            AutoEnqueueAlgorithm().run(feedsToUpdate)
            if (appPrefsFlow!!.value.enableAutoDl) AutoDownloadAlgorithm().run(feedsToUpdate)
        } finally {
            feedsToUpdate.clear()
            feedsToOnlyEnqueue.clear()
            feedsToOnlyDownload.clear()
            withContext(Dispatchers.Main + NonCancellable) { feedOperationText = "" }
        }
    }

    private suspend fun downloadPodcast(feed: Feed, nextPage: Boolean = false): Feed? {
        if (nextPage) feed.pageNr += 1
        val request = DownloadRequest(feed)
        if (force || feed.lastUpdateFailed) request.lastModified = null
        if (nextPage) request.urlOrig = feed.nextPageLink
        Logd(TAG) { "downloadPodcast nextPage: $nextPage ${feed.nextPageLink}"}
        val downloader = Downloader(request)
        var downloadResult: DownloadResult? = null
        var isSuccessful = true
        var reason: DownloadError? = null
        var reasonDetailed: String? = null
        var feedHandlerResult: FeedHandlerResult? = null
        var feed_: Feed? = null
        downloader.downloadFeed { source ->
            val feedRaw = Feed(request.sources[0], request.lastModified)
            if (nextPage) feedRaw.episodes = feed.episodes
            Logd(TAG) { "downloadPodcast feedRaw.episodes: ${feedRaw.episodes.size}"}
            feedRaw.id = request.feedfileId
            feedRaw.limitEpisodesCount = if (!fullUpdate || feed.sortForTrim == EpisodeSortOrder.DATE_DESC) feed.limitEpisodesCount else 0
            feedRaw.fillPreferences(false, Feed.AutoDeleteAction.GLOBAL, VolumeAdaptionSetting.OFF, request.username, request.password)
            request.arguments.let { feedRaw.pageNr = it.getInt(DownloadRequest.REQUEST_ARG_PAGE_NR, 0) }
            try {
                feedHandlerResult = PodcastHandler.parseFeed(source, feedRaw)
                Logd(TAG) { "downloadFeed Parsed ${feedRaw.title}" }
                if (feedRaw.title.isNullOrBlank()) throw InvalidFeedException("Feed has no title")
                for (item in feedRaw.episodes) if (item.title.isNullOrBlank()) LogFor(TAG, feedRaw, true, "episode ${item.id} title is empty", toastAnyway = true)
                if (feedRaw.images.isEmpty() && !feedRaw.downloadUrl.isNullOrBlank()) feedRaw.addImage(Image(feedRaw.downloadUrl!!))
                feedHandlerResult?.let { feed_ = it.feed }
                Logd(TAG) { "downloadFeed completed feed_: ${feed_?.title}" }
            } catch (e: SAXException) {
                isSuccessful = false
                Logs(TAG, e, "SAXException")
                reason = DownloadError.ERROR_PARSER_EXCEPTION
                reasonDetailed = e.message
            } catch (e: IOException) {
                isSuccessful = false
                Logs(TAG, e, "IOException")
                reason = DownloadError.ERROR_IO_ERROR
                reasonDetailed = e.message
            } catch (e: ParserConfigurationException) {
                isSuccessful = false
                Logs(TAG, e, "ParserConfigurationException")
                reason = DownloadError.ERROR_PARSER_EXCEPTION
                reasonDetailed = e.message
            } catch (e: PodcastHandler.UnsupportedFeedtypeException) {
                Logs(TAG, e, "UnsupportedFeedtypeException")
                isSuccessful = false
                reason = DownloadError.ERROR_UNSUPPORTED_TYPE
                if ("html".equals(e.rootElement, ignoreCase = true)) reason = DownloadError.ERROR_UNSUPPORTED_TYPE_HTML
                reasonDetailed = e.message
            } catch (e: InvalidFeedException) {
                Logs(TAG, e, "InvalidFeedException")
                isSuccessful = false
                reason = DownloadError.ERROR_PARSER_EXCEPTION
                reasonDetailed = e.message
            } finally {
                val feedFile = (request.destination).toUF()
                if (feedFile.exists()) {
                    feedFile.delete()
                    Logd(TAG) { "downloadFeed Deletion of file '" + feedFile.absPath + "' " }
                }
            }
            if (isSuccessful) downloadResult = DownloadResult(feedRaw, DownloadError.SUCCESS, true, "")

            if (!request.sources[0].isNullOrEmpty()) {
                suspend fun updateFeedDownloadURL(original: String, updated: String) {
                    Logd(TAG) { "updateFeedDownloadURL(original: $original, updated: $updated)" }
                    val feed = realm.query(Feed::class).query("downloadUrl == $0", original).first().find()
                    if (feed != null) upsert(feed) { it.downloadUrl = updated }
                }
                val redirectUrl: String? = feedHandlerResult?.redirectUrl
                when {
                    !downloader.permanentRedirectUrl.isNullOrEmpty() -> updateFeedDownloadURL(request.sources[0]!!, downloader.permanentRedirectUrl!!)
                    !redirectUrl.isNullOrBlank() && redirectUrl != request.sources[0] -> updateFeedDownloadURL(request.sources[0]!!, redirectUrl)
                }
            }
            if (downloadResult?.isSuccessful != true) {
                if (downloader.cancelled || downloader.result.reason == DownloadError.ERROR_DOWNLOAD_CANCELLED) {
                    Logd(TAG) { "downloadFeed: feed refresh cancelled, likely due to feed not changed: ${feed.title}" }
                    return@downloadFeed
                }
                LogFor(TAG, feed, false, "downloadFeed: feed update failed: unsuccessful. cancelled?")
                upsert(feed) { it.lastUpdateFailed = true }
                logDownloadResult(downloader.result)
                return@downloadFeed
            }
        }
        if (!isSuccessful) {
            onFail(feed, reasonDetailed ?: "", reason ?: DownloadError.ERROR_MISC)
            return null
        }
        return feed_
    }

    suspend fun updateFeed(feed: Feed) {
        if (feed.downloadUrl.isNullOrBlank() && feed.liveSearchString.isBlank()) return
        val feed_ = when {
            feed.isSynthetic() && feed.liveSearchString.isNotBlank() && !feed.liveSearchername.isNullOrBlank() -> {
                ((sourceClients.mapNotNull { it.mediaSearcher }) + AppleMediaSearcher()).find { it.name == feed.liveSearchername }?.let { s->
                    val remoteMediaLimit = 1000
                    val episodeSortOrder = EpisodeSortOrder.DATE_DESC
                    val results = mutableListOf<Episode>()
                    fun addItems(items: List<EpisodeIPC>, type: String?) {
                        val list = items.filter { fullUpdate || it.pubDate > feed.lastUpdateTime }.map { it.toEpisode().apply { feedType = type } }
                        if (list.isNotEmpty()) results.addAll(list)
                    }
                    val type = feedTypeOf(s)
                    val items = s.searchQuick(feed.liveSearchString)
                    Logd(TAG) { "updateFeed searchQuick ${s.name} items: ${items.size}" }
                    addItems(items, type)
                    var counter = results.size
                    while (results.size < remoteMediaLimit) {
                        val items = s.getMoreItems()
                        Logd(TAG) { "updateFeed searchRemoteMedia ${s.name} more items: ${items.size}" }
                        addItems(items, type)
                        if (counter >= results.size) break
                        counter = results.size
                    }
                    results.reorderWith(episodeSortOrder)
                    feed.episodes = results.toMutableList()
                }
                feed
            }
            feed.type in listOf(null, FeedType.Unknown.name, FeedType.RSS.name, FeedType.ATOM.name) -> {
                var f = downloadPodcast(feed)
                while (f != null && !f.nextPageLink.isNullOrBlank()) f = downloadPodcast(f, nextPage = true)
                f?.let { trimEpisodes(it, it.episodes) }
                f
            }
            else -> {
                val client = if (feed.type != null) typeClientMap[feed.type] else null
                when {
                    client != null -> {
                        val feedIpc = client.withProvider { it.feedToUpdate(feed.downloadUrl!!) }
                        if (feedIpc != null) {
                            val eList = mutableListOf<EpisodeIPC>()
                            var eipcs = client.withProvider { it.getEpisodes(EPISODE_BATCH_SIZE, if (fullUpdate) 0L else feed.lastUpdateTime) } ?: listOf()
                            while (eipcs.isNotEmpty()) {
                                if (fullUpdate) eList.addAll(eipcs)
                                else {
                                    val eps = mutableListOf<EpisodeIPC>()
                                    for (e in eipcs) if (e.pubDate > feed.lastUpdateTime) eps.add(e)
                                    if (eps.isEmpty()) break
                                    eList.addAll(eps)
                                }
                                val numEpisodes = eList.size
                                if (((!fullUpdate || feed.sortForTrim == EpisodeSortOrder.DATE_DESC) && feed.limitEpisodesCount in 1..<numEpisodes) || numEpisodes > EPISODES_LIMIT || eipcs.size < EPISODE_BATCH_SIZE) break
                                Logd(TAG) { "Subscribing eList: ${eList.size}" }
                                withContext(Dispatchers.Main) { feedOperationText = "${context.getString(R.string.refreshing)} ${eList.size}" }
                                eipcs = client.withProvider { it.getEpisodes(EPISODE_BATCH_SIZE, if (fullUpdate) 0L else feed.lastUpdateTime) } ?: listOf()
                            }
                            feedIpc.episodes = eList
                        }
                        if (feedIpc == null) LogFor(TAG, feed, false, "refreshFeed: feed update failed: external client can not update it.")
                        feedIpc?.toFeed()?.apply {
                            this.id = feed.id
                            this.title = feed.title
                            trimEpisodes(this, this.episodes)
                        }
                    }
                    else -> {
                        LogFor(TAG, feed, false, "refreshFeed: feed update failed: ${feed.type}, no external client can handle the type.")
                        null
                    }
                }
            }
        }

        Logd(TAG) { "refreshFeed feed_: ${feed_?.id} ${feed_?.title}" }
        if (feed_ != null) {
            val downloadStatus = DownloadResult(feed_, DownloadError.SUCCESS, true, "")
            if (fullUpdate) updateFeedFull(feed_, removeUnlistedItems = removeUnlisted, downloadStatus = downloadStatus)
            else updateFeedSimple(feed_, downloadStatus)

            if (!downloadStatus.isSuccessful) {
                LogFor(TAG, feed, false, "refreshFeed: feed update failed: unsuccessful. cancelled?")
                upsert(feed) { it.lastUpdateFailed = true }
            }
            logDownloadResult(downloadStatus)
        } else {
            LogFor(TAG, feed, false, "refreshFeed: feed update failed: unsuccessful. cancelled?")
            upsert(feed) { it.lastUpdateFailed = true }
        }
    }

    class InvalidFeedException(message: String?) : Exception(message)

    companion object {
        private const val TAG = "Updater"

        private fun fillExtras(episode: Episode, feed: Feed, client: SourceGatewayClient?) {
            episode.feedId = feed.id
            if (appPrefsFlow!!.value.fetchmediaSizes && !feed.isLocal && !feed.prefStreamOverDownload && canCheckMediaSize(episode)) runBlocking { episode.fetchMediaSize(false) }
            if (!feed.hasVideoMedia && episode.mediaType == MediaType.VIDEO) feed.hasVideoMedia = true
            Logd(TAG) { "fillExtras chapters: ${episode.chapters.size} accessibility: ${episode.accessibility} episode: ${episode.title}"}
        }

        fun List<Episode>.keys(selector: (Episode) -> String?): Set<String> = mapNotNull { selector(it)?.takeIf(String::isNotEmpty) }.toSet()

        private fun delisted(newList: List<Episode>, existList: List<Episode>): List<Episode> {
            val ids = newList.keys { it.identifier }
            val allTitles = newList.keys { it.title }
            val titlesWithoutId = newList.filter { it.identifier.isNullOrEmpty() }.keys { it.title }
            val urlSets = listOf(false, true).flatMap { hasId -> listOf(false, true).map { hasTitle ->
                (hasId to hasTitle) to newList.filter { (!hasId || it.identifier.isNullOrEmpty()) && (!hasTitle || it.title.isNullOrEmpty()) }.keys { it.downloadUrl }
            } }.toMap()
            return existList.filterNot { e ->
                val hasId = !e.identifier.isNullOrEmpty()
                val hasTitle = !e.title.isNullOrEmpty()
                e.isWorthy || (hasId && e.identifier in ids) || (hasTitle && e.title in if (hasId) titlesWithoutId else allTitles) || e.downloadUrl in urlSets.getValue(hasId to hasTitle)
            }
        }

        suspend fun updateFeedFull(newFeed: Feed, removeUnlistedItems: Boolean = false, overwriteStates: Boolean = false, downloadStatus: DownloadResult? = null) {
            Logd(TAG) { "updateFeedFull feed: ${newFeed.title}" }
            //        showStackTrace()

            Logd(TAG) { "updateFeedFull newFeed id: ${newFeed.id} episodes: ${newFeed.episodes.size}" }
            Logd(TAG) { "updateFeedFull newFeed isLocal: ${newFeed.isLocal} volumeId: ${newFeed.volumeId}" }
            // Look up feed in the feedslist
            val savedFeed = feedByIdentityOrID(newFeed, true)
            if (savedFeed == null) {
                Logd(TAG) { "" }
                addNewFeed(newFeed)
                return
            }
            Logd(TAG) { "updateFeedFull Feed with title " + newFeed.title + " already exists. Syncing new with existing one."}
            newFeed.episodes.sortedByDescending { it.pubDate }
            if (newFeed.pageNr == savedFeed.pageNr) {
                if (overwriteStates) savedFeed.updateFromOther(newFeed, true)
                else if (savedFeed.differentFrom(newFeed)) {
                    Logd(TAG) { "updateFeedFull Feed has updated attribute values. Updating old feed's attributes" }
                    savedFeed.updateFromOther(newFeed)
                }
            }
            Logd(TAG) { "updateFeedFull savedFeed.isLocal: ${savedFeed.isLocal} savedFeed.prefStreamOverDownload: ${savedFeed.prefStreamOverDownload}" }
            var idLong = getEntityId()
            //    val oldestDate = realm.query(Episode::class).query("feedId == ${savedFeed.id} SORT (pubDate ASC)").first().find()?.pubDate ?: 0L
            var nNew = 0
            var nUpdated = 0
            var idx = 0
            val newestDate = realm.query(Episode::class).query("feedId == ${savedFeed.id} SORT (pubDate DESC)").first().find()?.pubDate ?: 0L
            val client = if (savedFeed.type != null) typeClientMap[savedFeed.type] else null
            realm.write {
                for (episode in newFeed.episodes) {
                    val existings = guessDuplicates(episode, savedFeed)
                    if (existings.isNotEmpty()) {
                        if (existings.size > 1) {
                            Loge(TAG, "found duplicate episodes in feed: ${savedFeed.title}")
                            val candidates = query(Episode::class, "id IN $0", existings.map { it.id }).find()
                            for (e in candidates) for (e1 in candidates) if (e.id != e1.id) e.related.add(e1)
                        }
                        if (!newFeed.isLocal) existings[0].identifier = episode.identifier
                        existings[0].updateFromOther(episode, includeState = overwriteStates, includeDuration = existings[0].playState < EpisodeState.PROGRESS.code)
                        fillExtras(existings[0], savedFeed, client)
                        if (!newFeed.isLocal && isSyncProviderConnected && existings[0].isPlayed()) enqueueSyncEpisodeDuration(existings[0])
                        nUpdated++
                    } else {
                        nNew++
                        episode.id = idLong++
                        fillExtras(episode, savedFeed, client)
                        if (newestDate <= episode.pubDate) episode.setPlayState(EpisodeState.NEW)
                        copyToRealm(episode)
                    }
                    if (idx++ % 50 == 0) feedOperationText = "${getAppContext().getString(R.string.refreshing)} $idx/${newFeed.episodes.size}"
                }
            }
            downloadStatus?.addDetail("Added new episodes: $nNew")
            downloadStatus?.addDetail("Updated existing episodes: $nUpdated")

            // identify episodes to be removed
            if (removeUnlistedItems) {
                Logd(TAG) { "updateFeedFull building newFeedAssistant" }
                val savedList = getEpisodes(null, null, feedId=savedFeed.id, copy = false)
                val unlistedUnworthies = delisted(newFeed.episodes, savedList)
                if (unlistedUnworthies.isNotEmpty()) {
                    Logd(TAG) { "updateFeedFull erasing unlistedUnworthies: ${unlistedUnworthies.size}"}
                    eraseEpisodes(unlistedUnworthies)
                    downloadStatus?.addDetail("Erased unlisted episodes: ${unlistedUnworthies.size}")
                }
            }
            newFeed.episodes.clear()
            val nTrimmed = trimEpisodes(savedFeed)
            downloadStatus?.addDetail("Trimmed episodes: $nTrimmed")

            savedFeed.lastUpdate = newFeed.lastUpdate
            savedFeed.lastUpdateTime = nowInMillis()
            savedFeed.lastFullUpdateTime = nowInMillis()
            savedFeed.type = newFeed.type
            savedFeed.lastUpdateFailed = false
            Logd(TAG) { "updateFeedFull savedFeed lastFullUpdateTime: ${savedFeed.lastFullUpdateTime}" }

            val feed = upsert(savedFeed) {}
            sumup(feed)
        }

        suspend fun updateFeedSimple(newFeed: Feed, downloadStatus: DownloadResult? = null) {
            Logd(TAG) { "updateFeedSimple called on feed: ${newFeed.title}" }
            val savedFeed = feedByIdentityOrID(newFeed, true)
            if (savedFeed == null) {
                downloadStatus?.let {
                    it.isSuccessful = false
                    it.addDetail("updateFeedSimple existing feed not found")
                }
                return
            }

            Logd(TAG) { "Feed with title " + newFeed.title + " already exists. Syncing new with existing one." }
            newFeed.episodes.sortedByDescending { it.pubDate }
            if (newFeed.pageNr == savedFeed.pageNr) {
                if (savedFeed.differentFrom(newFeed)) {
                    Logd(TAG) { "Feed has updated attribute values. Updating old feed's attributes" }
                    savedFeed.updateFromOther(newFeed)
                }
            }
            val recents = realm.query(Episode::class).query("feedId == ${savedFeed.id} SORT (pubDate DESC) LIMIT(5)").find()
            val recentUrls = recents.map { it.downloadUrl}
            val recentTitles = recents.map { it.title }
            val newestDate = if (recents.isNotEmpty()) recents[0].pubDate else savedFeed.lastUpdateTime
            var idLong = getEntityId()
            Logd(TAG) { "updateFeedSimple building savedFeedAssistant" }

            var nNew = 0
            val client = if (savedFeed.type != null) typeClientMap[savedFeed.type] else null
            // Look for new or updated Items
            for (idx in newFeed.episodes.indices) {
                var episode = newFeed.episodes[idx]
                if (episode.duration < 1000 && !savedFeed.acceptTinyEpisodes) {
                    //            LogtFor(TAG, episode.id, "new episode duration less than 1 second, ignored. in Feed: ${newFeed.title}")
                    Logd(TAG) { "new episode duration less than 1 second, ignored. in Feed: ${newFeed.title}" }
                    downloadStatus?.addDetail("new episode duration less than 1 second, ignored: ${episode.title}")
                    continue
                }
                if (episode.pubDate <= newestDate || episode.downloadUrl in recentUrls || episode.title in recentTitles) continue
                nNew++
                Logd(TAG) { "Found new episode: ${episode.title}" }
                episode.id = idLong++
                fillExtras(episode, savedFeed, client)
                Logd(TAG) { "Marking episode published on ${episode.pubDate} new, prior most recent date = $newestDate" }
                episode = upsert(episode) { it.setPlayState(EpisodeState.NEW) }
            }
            downloadStatus?.addDetail("Added new episodes: $nNew")

            val nTrimmed = trimEpisodes(savedFeed)
            downloadStatus?.addDetail("trimmed episodes: $nTrimmed")

            // update attributes
            savedFeed.lastUpdate = newFeed.lastUpdate
            savedFeed.lastUpdateTime = nowInMillis()
            savedFeed.type = newFeed.type
            savedFeed.lastUpdateFailed = false
            val feed = upsert(savedFeed) {}

            sumup(feed)
        }

        fun createNotification(titles: List<String>?): Notification {
            val context = getAppContext()
            var contentText = ""
            var bigText: String? = ""
            if (titles != null) {
                contentText = context.resources.getQuantityString(R.plurals.downloads_left, titles.size, titles.size)
                bigText = titles.joinToString("\n") { "• $it" }
            }
            return NotificationCompat.Builder(context, CHANNEL_ID.refreshing.name)
                .setContentTitle(context.getString(R.string.download_notification_title_feeds))
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                .setSmallIcon(R.drawable.ic_notification_sync)
                .setOngoing(true)
//                .addAction(R.drawable.ic_cancel, context.getString(R.string.cancel_label), WorkManager.getInstance(context).createCancelPendingIntent(id))
                .build()
        }
    }
}