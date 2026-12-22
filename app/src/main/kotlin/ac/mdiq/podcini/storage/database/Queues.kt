package ac.mdiq.podcini.storage.database

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.playback.actQueueFlow
import ac.mdiq.podcini.playback.theatres
import ac.mdiq.podcini.shared.getEntityId
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.PlayQueue
import ac.mdiq.podcini.storage.model.QueueEntry
import ac.mdiq.podcini.storage.model.VIRTUAL_QUEUE_ID
import ac.mdiq.podcini.storage.specs.EnqueueLocation
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.utils.EventFlow
import ac.mdiq.podcini.utils.FlowEvent.QueueEvent
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.timeIt
import io.github.xilinjia.krdb.notifications.ResultsChange
import io.github.xilinjia.krdb.notifications.UpdatedResults
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.random.Random

private const val TAG = "Queues"

const val QUEUE_POSITION_DELTA = 10000L
const val VIRTUAL_QUEUE_SIZE = 50

val queuesFlow = realm.query(PlayQueue::class).sort("name").asFlow()
var queuesLive = realm.query(PlayQueue::class).sort("name").find()
    private set
private var virQueue = PlayQueue()
var queuesMonitorJob: Job? = null

fun initQueues() {
    Logd(TAG) { "initQueues called " }
    timeIt("$TAG start of initQueues")

    appIOScope.launch {
        Logd(TAG) { "starting queues queuesLive: ${queuesLive.size}" }
        if (queuesLive.isEmpty()) {
            realm.write {
                for (i in 0..4) {
                    Logd(TAG) { "creating queue id: $i" }
                    val q = PlayQueue()
                    if (i == 0) q.name = "Default"
                    else {
                        q.id = i.toLong()
                        q.name = "Queue $i"
                    }
                    copyToRealm(q)
                }
            }
        }
        virQueue = realm.query(PlayQueue::class).query("id == $VIRTUAL_QUEUE_ID").first().find() ?: run {
            val vq = PlayQueue()
            vq.id = VIRTUAL_QUEUE_ID
            vq.name = "Virtual"
            upsert(vq) {}
        }
    }
    timeIt("$TAG start of initQueues")
}

fun monitorQueues() {
    if (queuesMonitorJob != null) return
    queuesMonitorJob = appIOScope.launch {
        queuesFlow.collect { changes: ResultsChange<PlayQueue> ->
            queuesLive = changes.list
            queuesLive.find { it.id == actQueueFlow.value.id }?.let { actQueueFlow.update { it } }
            Logd(TAG) { "queuesLive updated" }
            when (changes) {
                is UpdatedResults -> {
                    when {
                        changes.insertions.isNotEmpty() -> {}
                        changes.changes.isNotEmpty() -> {}
                        changes.deletions.isNotEmpty() -> {}
                        else -> {}
                    }
                }
                else -> {}
            }
        }
    }
}

fun cancelQueuesMonitor() {
    queuesMonitorJob?.cancel()
}

var curIndexInActQueue = -1

fun inQueueEpisodeIdSet(): Set<Long> {
    Logd(TAG) { "getQueueIDList() called" }
    return realm.query(QueueEntry::class).find().map { it.episodeId }.toSet()
}

suspend fun persistOrdered(episodes: List<Episode>, queueEntries: List<QueueEntry>) {
    realm.write {
        for (i in episodes.indices) {
            val e = episodes[i]
            val qe = queueEntries.find { it.episodeId == e.id }
            if (qe == null) {
                Loge(TAG, "Can't find queueEntry for episode: ${e.title}")
                continue
            }
            findLatest(qe)?.position = (i+1) * QUEUE_POSITION_DELTA
        }
    }
}

suspend fun addToAssQueue(episodes: List<Episode>) {
    Logd(TAG) { "addToAssQueue( ... ) called" }
    val mapByFeed = episodes.groupBy { it.feedId }
    for ([key, episodes_] in mapByFeed) {
        val fid = key ?: continue
        val f = feedsMap[fid] ?: continue
        val q = f.queue ?: continue
        addToQueue(episodes_, q)
    }
}

suspend fun addToQueue(episodes: List<Episode>, queue: PlayQueue) {
    Logd(TAG) { "addToQueue( ... ) called" }
    if (queue.isVirtual()) {
        Loge(TAG, "Current queue is virtual, ignored")
        return
    }
    val curPlaying = if (queue.id == actQueueFlow.value.id) theatres[0].mPlayerFlow.value?.curMediaFlow?.value else null
    realm.write {
        for (e in episodes) {
            var qes = queue.entries
            if (qes.indexOfFirst { it.episodeId == e.id } >= 0) continue
            val insertPosition = if (queue.autoSort) 0 else {
                qes = queue.entries
                calcPosition(qes, EnqueueLocation.fromCode(queue.enqueueLocation), curPlaying)
            }
            Logd(TAG) { "addToQueue insertPosition: $insertPosition" }
            val qe = QueueEntry().apply {
                id = getEntityId()
                queueId = queue.id
                episodeId = e.id
                position = insertPosition
            }
            copyToRealm(qe)
        }
    }
    val toSetStat = episodes.filter { it.playState < EpisodeState.QUEUE.code }
    if (toSetStat.isNotEmpty()) realm.write { for (e in toSetStat) findLatest(e)?.setPlayState(EpisodeState.QUEUE, false) }
    if (queue.autoSort) queue.sort()
}

suspend fun queueToVirtual(episode: Episode, episodes: List<Episode>, listIdentity: String, sortOrder: EpisodeSortOrder, playInSequence: Boolean = true) {
    Logd(TAG) { "queueToVirtual ${virQueue.identity} $listIdentity ${episodes.size}" }
    virQueue = queuesLive.find { it.id == VIRTUAL_QUEUE_ID } ?: return
    if (virQueue.identity != listIdentity || !virQueue.contains(episode)) {
        val index = episodes.indexOfFirst { it.id == episode.id }
        if (index >= 0) {
            Logd(TAG) { "queueToVirtual index: $index" }
            realm.write {
                val qes = query(QueueEntry::class).query("queueId == $VIRTUAL_QUEUE_ID").find()
                delete(qes)
            }
            val eIdsToQueue = episodes.subList(index, min(episodes.size, index + VIRTUAL_QUEUE_SIZE)).map { it.id }
            virQueue = upsert(virQueue) { q ->
                q.identity = listIdentity
                q.playInSequence = playInSequence
                q.sortOrder = sortOrder
            }
            var ip = QUEUE_POSITION_DELTA
            realm.write {
                for (eid in eIdsToQueue) {
                    val qe = QueueEntry().apply {
                        id = getEntityId()
                        queueId = virQueue.id
                        episodeId = eid
                        position = ip
                    }
                    copyToRealm(qe)
                    ip += QUEUE_POSITION_DELTA
                }
            }
            actQueueFlow.update { virQueue }
            Logt(TAG, "first ${virQueue.size()} episodes are added to the Virtual queue")
        }
    } else actQueueFlow.update { virQueue }
}


suspend fun smartRemoveFromQueues(item_: Episode, queues_: List<PlayQueue> = listOf()) {
    Logd(TAG) { "smartRemoveFromAllQueues: ${item_.title}" }
    var item = item_
    val almostEnded = item.hasAlmostEnded()
    if (almostEnded) {
        item = upsert(item) {
            it.playbackCompletionTime = nowInMillis()
            if (it.playState == EpisodeState.FOREVER.code) it.repeatTime = it.repeatInterval + nowInMillis()
            if (it.playState < EpisodeState.PLAYED.code && !shouldPreserve(it.playState)) it.setPlayState(EpisodeState.PLAYED)
        }
    }
    if (item.playState < EpisodeState.SKIPPED.code && !shouldPreserve(item.playState)) {
        val stat = if (item.lastPlayedTime > 0L) EpisodeState.SKIPPED else EpisodeState.PASSED
        item = upsert(item) { it.setPlayState(stat, resetPosition = false) }
    }
    val queues = queues_.ifEmpty { queuesLive }
    for (q in queues) {
        if (q.id != actQueueFlow.value.id && q.contains(item)) removeFromQueue(q, listOf(item))
    }
    //        ensure actQueueFlow.value is last updated
    if (actQueueFlow.value.id in queues.map { it.id }) {
        Logd(TAG) { "actQueueFlow.value: [${actQueueFlow.value.name}]" }
        val qes = actQueueFlow.value.entries
        val curMediaId0 = theatres[0].mPlayerFlow.value?.curMediaFlow?.value?.id
        val curMediaId1 = theatres[1].mPlayerFlow.value?.curMediaFlow?.value?.id
        curIndexInActQueue = qes.indexOfFirst { it.episodeId == curMediaId0 || it.episodeId == curMediaId1 }
        if (actQueueFlow.value.size() > 0 && actQueueFlow.value.contains(item)) removeFromQueue(actQueueFlow.value, listOf(item))
        else upsert(actQueueFlow.value) { it.update() }
    }
}

suspend fun removeFromAllQueues(episodes: Collection<Episode>, playState: EpisodeState? = null, exceptActQueue: Boolean = false) {
    Logd(TAG) { "removeFromAllQueuesSync called " }
    for (q in queuesLive) {
        if (q.id != actQueueFlow.value.id) removeFromQueue(q, episodes, playState)
    }
    if (exceptActQueue) return

    //        ensure actQueueFlow.value is last updated
    val qes = actQueueFlow.value.entries
    val curMediaId0 = theatres[0].mPlayerFlow.value?.curMediaFlow?.value?.id
    val curMediaId1 = theatres[1].mPlayerFlow.value?.curMediaFlow?.value?.id
    curIndexInActQueue = qes.indexOfFirst { it.episodeId == curMediaId0 || it.episodeId == curMediaId1 }
    if (actQueueFlow.value.size() > 0) removeFromQueue(actQueueFlow.value, episodes, playState)
}

internal suspend fun removeFromQueue(queue_: PlayQueue?, episodes: Collection<Episode>, playState: EpisodeState? = null) {
//    Logd(TAG) { "removeFromQueue called ${queue_?.name}" }
    val queue = queue_ ?: actQueueFlow.value
    if (queue.size() == 0) {
        queue.checkAndFill()
        return
    }
    if (episodes.isEmpty()) return
    val removeFromActQueue = mutableListOf<Episode>()
    realm.write {
        val qes = query(QueueEntry::class).query("queueId == $0 AND episodeId IN $1", queue.id, episodes.map { it.id }).find()
        if (qes.isNotEmpty()) {
            findLatest(queue)?.let {
                for (qe in qes) {
                    val id = qe.episodeId
                    it.idsBinList.remove(id)
                    it.idsBinList.add(id)
                }
                it.trimBin()
                it.update()
            }
            for (e in episodes) {
                if (qes.indexOfFirst { it.episodeId == e.id } >= 0) {
                    if (playState != null && e.playState == EpisodeState.QUEUE.code) query(Episode::class).query("id == ${e.id}").first().find()?.setPlayState(playState)
                    if (queue.id == actQueueFlow.value.id) removeFromActQueue.add(e)
                }
            }
            delete(qes)
        }
        val qqes = query(QueueEntry::class).query("queueId == $0", queue.id).find()
        val eps = query(Episode::class).query("id IN $0", qqes.map { it.episodeId }).find()
        if (eps.size < qqes.size) {
            for (qe in qqes) {
                val e = query(Episode::class).query("id == $0", qe.episodeId).find()
                if (e.isEmpty()) delete(qe)
            }
        }
    }
    if (removeFromActQueue.isNotEmpty()) EventFlow.postEvent(QueueEvent.removed(removeFromActQueue))
    queue.checkAndFill()
}

suspend fun removeFromAllQueuesQuiet(episodeIds: List<Long>, updateState: Boolean = true) {
    Logd(TAG) { "removeFromAllQueuesQuiet called " }

    suspend fun doit(q: PlayQueue, isActQueue: Boolean = false) {
        if (q.size() == 0) {
            if (isActQueue) upsert(q) { it.update() }
            q.checkAndFill()
            return
        }
        val qes = realm.query(QueueEntry::class).query("queueId == $0 AND episodeId IN $1", q.id, episodeIds).find()
        val idsInQueuesToRemove = qes.map { it.episodeId }
        if (idsInQueuesToRemove.isNotEmpty()) {
            realm.write { for (qe in qes) findLatest(qe)?.let { delete(it) } }
            if (updateState) {
                val eList = realm.query(Episode::class).query("id IN $0 AND playState < ${EpisodeState.SKIPPED.code}", idsInQueuesToRemove).find().filter { !shouldPreserve(it.playState) }
                if (eList.isNotEmpty()) realm.write { for (e in eList) findLatest(e)?.setPlayState(EpisodeState.SKIPPED, false) }
            }
            val qNew = upsert(q) {
                it.idsBinList.removeAll(idsInQueuesToRemove)
                it.idsBinList.addAll(idsInQueuesToRemove)
                it.trimBin()
                it.update()
            }
            qNew.checkAndFill()
        }
    }

    for (q in queuesLive) {
        if (q.id == actQueueFlow.value.id) continue
        doit(q)
    }
    //        ensure actQueueFlow.value is last updated
    doit(actQueueFlow.value, true)
}

private fun calcPosition(queueEntries: List<QueueEntry>, loc: EnqueueLocation, currentPlaying: Episode?): Long {
    if (queueEntries.isEmpty()) return 0

    fun getCurrentlyPlayingPosition(): Int {
        if (currentPlaying == null) return -1
        val curPlayingItemId = currentPlaying.id
        for (i in queueEntries.indices) if (curPlayingItemId == queueEntries[i].episodeId) return i
        return -1
    }
    val size = queueEntries.size
    return when (loc) {
        EnqueueLocation.BACK -> queueEntries[size-1].position + QUEUE_POSITION_DELTA
        EnqueueLocation.FRONT -> QUEUE_POSITION_DELTA / 2
        EnqueueLocation.AFTER_CURRENTLY_PLAYING -> {
            val curPlayPos = getCurrentlyPlayingPosition()
            if (curPlayPos in 0..<size) queueEntries[curPlayPos].position + QUEUE_POSITION_DELTA / 2 else QUEUE_POSITION_DELTA / 2
        }
        EnqueueLocation.RANDOM -> queueEntries[Random.nextInt(queueEntries.size)].position + QUEUE_POSITION_DELTA / 2
    }
}

