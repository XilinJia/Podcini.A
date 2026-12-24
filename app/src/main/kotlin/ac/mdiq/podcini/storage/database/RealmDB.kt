package ac.mdiq.podcini.storage.database

import ac.mdiq.podcini.BuildConfig
import ac.mdiq.podcini.storage.model.AppAttribs
import ac.mdiq.podcini.storage.model.AppPrefs
import ac.mdiq.podcini.storage.model.AutoDLEQ
import ac.mdiq.podcini.storage.model.CaptionCue
import ac.mdiq.podcini.storage.model.Chapter
import ac.mdiq.podcini.storage.model.CurrentState
import ac.mdiq.podcini.storage.model.DownloadResult
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.FacetsPrefs
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.FeedFunding
import ac.mdiq.podcini.storage.model.Image
import ac.mdiq.podcini.storage.model.Mark
import ac.mdiq.podcini.storage.model.PAFeed
import ac.mdiq.podcini.storage.model.PlayQueue
import ac.mdiq.podcini.storage.model.QueueEntry
import ac.mdiq.podcini.storage.model.ShareLog
import ac.mdiq.podcini.storage.model.SleepPrefs
import ac.mdiq.podcini.storage.model.SubscriptionLog
import ac.mdiq.podcini.storage.model.SubscriptionsPrefs
import ac.mdiq.podcini.storage.model.SyncPrefs
import ac.mdiq.podcini.storage.model.Timer
import ac.mdiq.podcini.storage.model.Todo
import ac.mdiq.podcini.storage.model.TranscriptMeta
import ac.mdiq.podcini.storage.model.Volume
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.FeedType
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Logs
import android.util.Log
import io.github.xilinjia.krdb.MutableRealm
import io.github.xilinjia.krdb.Realm
import io.github.xilinjia.krdb.RealmConfiguration
import io.github.xilinjia.krdb.UpdatePolicy
import io.github.xilinjia.krdb.dynamic.getNullableValue
import io.github.xilinjia.krdb.dynamic.getValue
import io.github.xilinjia.krdb.dynamic.getValueSet
import io.github.xilinjia.krdb.ext.isManaged
import io.github.xilinjia.krdb.ext.realmListOf
import io.github.xilinjia.krdb.ext.toRealmList
import io.github.xilinjia.krdb.types.EmbeddedRealmObject
import io.github.xilinjia.krdb.types.RealmObject
import io.github.xilinjia.krdb.types.TypedRealmObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

val migrationStep = MutableStateFlow("")
val migrationProg = MutableStateFlow("")

private const val TAG = "RealmDB"

val config: RealmConfiguration by lazy {
    RealmConfiguration.Builder(schema = setOf(
        Volume::class,
        Feed::class,
        FeedFunding::class,
        AutoDLEQ::class,
        Episode::class,
        Image::class,
        CurrentState::class,
        PlayQueue::class,
        QueueEntry::class,
        DownloadResult::class,
        ShareLog::class,
        SubscriptionLog::class,
        Chapter::class,
        TranscriptMeta::class,
        CaptionCue::class,
        Todo::class,
        Mark::class,
        Timer::class,
        PAFeed::class,
        AppAttribs::class,
        AppPrefs::class,
        SubscriptionsPrefs::class,
        FacetsPrefs::class,
        SleepPrefs::class,
        SyncPrefs::class,
    )).name("Podcini.realm").schemaVersion(182)
        .migration({ mContext ->
            val oldRealm = mContext.oldRealm // old realm using the previous schema
            val newRealm = mContext.newRealm // new realm using the new schema
            if (oldRealm.schemaVersion() < 157) {
                migrationStep.update {  "migrating for 157" }
                Log.d(TAG, "migrating DB from below 157")
                var feeds = oldRealm.query("Feed").find().toList()
                var count = 0
                migrationProg.update { "feeds $count/${feeds.size}" }
                for (f in feeds) {
                    val id = f.getValue<Long>("id")
                    Log.d(TAG, "migrating feed: $id")
                    val fNew = newRealm.query("Feed", "id == $id").first().find()
                    if (fNew != null) {
                        val dleq = AutoDLEQ()
                        val filterStringADL = f.getValue<String>("filterStringADL")
                        dleq.filterStringADL = filterStringADL
                        val durationFloorADL = f.getValue<Long>("durationFloorADL")
//                        dleq.durationFloorADL = durationFloorADL.toInt()
                        val durationCeilingADL = f.getValue<Long>("durationCeilingADL")
//                        dleq.durationCeilingADL = durationCeilingADL.toInt()
                        val sortOrderCodeADL = f.getValue<Long>("sortOrderCodeADL")
                        dleq.sortOrderCodeADL = sortOrderCodeADL.toInt()
                        val autoDLInclude = f.getNullableValue<String>("autoDLInclude")
                        dleq.autoDLInclude = autoDLInclude
                        val autoDLExclude = f.getNullableValue<String>("autoDLExclude")
                        dleq.autoDLExclude = autoDLExclude
                        val autoDLMinDuration = f.getValue<Long>("autoDLMinDuration")
                        dleq.autoDLMinDuration = autoDLMinDuration.toInt()
                        val autoDLMaxDuration = f.getValue<Long>("autoDLMinDuration")
                        dleq.autoDLMaxDuration = autoDLMaxDuration.toInt()
                        val markExcludedPlayed = f.getValue<Boolean>("markExcludedPlayed")
                        dleq.markExcludedPlayed = markExcludedPlayed
                        val autoDLPolicyCode = f.getValue<Long>("autoDLPolicyCode")
                        dleq.autoDLPolicyCode = autoDLPolicyCode.toInt()
                        val autoDLPolicyReplace = f.getValue<Boolean>("autoDLPolicyReplace")
                        dleq.autoDLPolicyReplace = autoDLPolicyReplace
                        val dleqs = realmListOf(dleq)
                        fNew.set("autoDLEQs", dleqs)
                    } else Log.d(TAG, "fNew is null")
                    migrationProg.update { "feeds ${++count}/${feeds.size}" }
                }
            }
            if (oldRealm.schemaVersion() < 163) {
                migrationStep.update { "migrating for 163" }
                Log.d(TAG, "migrating DB from below 163")
                val feeds = oldRealm.query("Feed").find().toList()
                var count = 0
                migrationProg.update { "feeds $count/${feeds.size}" }
                for (f in feeds) {
                    val id = f.getValue<Long>("id")
                    Log.d(TAG, "migrating feed: $id")
                    val fNew = newRealm.query("Feed", "id == $id").first().find()
                    if (fNew != null) {
                        val imgurl = f.getNullableValue<String>("imageUrl")
                        if (!imgurl.isNullOrBlank()) {
                            val images = realmListOf(Image(imgurl))
                            fNew.set("images", images)
                        }
                    }
                    migrationProg.update { "feeds ${++count}/${feeds.size}" }
                }
                var offset = 0
                migrationProg.update { "episodes $offset" }
                while (true) {
                    Log.d(TAG, "migrating episodes: $offset")
                    val episodes = oldRealm.query("Episode").query("imageUrl != nil").find().drop(offset).take(1000)
                    if (episodes.isEmpty()) break
                    for (e in episodes) {
                        val id = e.getValue<Long>("id")
                        val eNew = newRealm.query("Episode", "id == $id").first().find()
                        if (eNew != null) {
                            val imgurl = e.getNullableValue<String>("imageUrl")
                            if (!imgurl.isNullOrBlank()) {
                                val images = realmListOf(Image(imgurl))
                                eNew.set("images", images)
                            }
                        }
                    }
                    offset += episodes.size
                    migrationProg.update { "episodes $offset" }
                }
                Log.d(TAG, "migrating DB below 163 complete")
            }
            if (oldRealm.schemaVersion() < 168) {
                migrationStep.update { "migrating for 168" }
                Log.d(TAG, "migrating DB from below 168")
                val feeds = oldRealm.query("Feed").query("type == 'YOUTUBE'").find().toList()
                var count = 0
                migrationProg.update { "feeds $count/${feeds.size}" }
                for (f in feeds) {
                    val id = f.getValue<Long>("id")
                    Log.d(TAG, "migrating feed: $id")
                    val fNew = newRealm.query("Feed", "id == $id").first().find()
                    fNew?.set("type", FeedType.YouTube.name)
                    migrationProg.update { "feeds ${++count}/${feeds.size}" }
                }
                Log.d(TAG, "migrating DB below 168 complete")
            }
            if (oldRealm.schemaVersion() < 171) {
                migrationStep.update { "migrating for 171" }
                Log.d(TAG, "migrating DB from below 171")
                val todos = oldRealm.query("Todo").find().toList()
                var count = 0
                migrationProg.update { "feeds $count/${todos.size}" }
                for (t in todos) {
                    val id = t.getValue<Long>("id")
                    val title = t.getValue<String>("title")
                    val note = t.getValue<String>("note")
                    Log.d(TAG, "migrating todo: $id")
                    val tNew = newRealm.query("Todo", "id == $id").first().find()
                    tNew?.set("note", "$title\n$note")
                    migrationProg.update { "feeds ${++count}/${todos.size}" }
                }
                Log.d(TAG, "migrating DB below 171 complete")
            }
            if (oldRealm.schemaVersion() < 174) {
                migrationStep.update { "migrating for 174" }
                Log.d(TAG, "migrating DB from below 174")
                var offset = 0
                migrationProg.update { "episodes $offset" }
                while (true) {
                    Log.d(TAG, "migrating episodes: $offset")
                    val episodes = oldRealm.query("Episode").query("playState == ${EpisodeState.AGAIN.code} OR playState == ${EpisodeState.FOREVER.code}").find().drop(offset).take(1000)
                    if (episodes.isEmpty()) break
                    for (e in episodes) {
                        val id = e.getValue<Long>("id")
                        val eNew = newRealm.query("Episode", "id == $id").first().find()
                        eNew?.set("hasSetRepeat", true)
                    }
                    offset += episodes.size
                    migrationProg.update { "episodes $offset" }
                }
                Log.d(TAG, "migrating DB below 174 complete")
            }
            if (oldRealm.schemaVersion() < 177) {
                migrationStep.update { "migrating for 177" }
                Log.d(TAG, "migrating DB from below 177")
                var offset = 0
                migrationProg.update { "episodes $offset" }
                while (true) {
                    Log.d(TAG, "migrating episodes: $offset")
                    val episodes = oldRealm.query("Episode").query("marks.@count > 0").find().drop(offset).take(1000)
                    if (episodes.isEmpty()) break
                    for (e in episodes) {
                        val marks = e.getValueSet<Long>("marks").map { Mark(it) }.toRealmList()
                        val id = e.getValue<Long>("id")
                        val eNew = newRealm.query("Episode", "id == $id").first().find()
                        eNew?.set("marks", marks)
                    }
                    offset += episodes.size
                    migrationProg.update { "episodes $offset" }
                }
                Log.d(TAG, "migrating DB below 177 complete")
            }
        })
        .compactOnLaunch()
        .build()
}

lateinit var realm: Realm
    private set

fun getRealmInstance() {
    if (::realm.isInitialized) return
    realm = Realm.open(config)
}

fun <T : TypedRealmObject> unmanaged(entity: T) : T {
    if (BuildConfig.DEBUG) {
        val stackTrace = Thread.currentThread().stackTrace
        val caller = if (stackTrace.size > 3) stackTrace[3] else null
        Logd(TAG) { "${caller?.className}.${caller?.methodName} unmanaged: ${entity.javaClass.simpleName}" }
    }
    return if (entity.isManaged()) realm.copyFromRealm(entity) else entity
}

suspend fun <T : TypedRealmObject> update(entity: T, block: MutableRealm.(T) -> Unit) : T {
    return realm.write {
        val result: T = findLatest(entity)?.let {
            block(it)
            it
        } ?: entity
        result
    }
}

suspend fun <T : RealmObject> upsert(entity: T, block: MutableRealm.(T) -> Unit) : T {
//    stackTraceShort()
    return realm.write {
        var result: T = entity
        if (entity.isManaged()) {
            result = findLatest(entity)?.let {
                block(it)
                it
            } ?: entity
        } else {
            try {
                result = copyToRealm(entity, UpdatePolicy.ALL).let {
                    block(it)
                    it
                }
            } catch (e: Exception) {
                Logs(TAG, e, "copyToRealm error")
//                showStackTrace()
            }
        }
        result
    }
}

fun <T : RealmObject> upsertBlk(entity: T, block: MutableRealm.(T) -> Unit) : T {
//    if (BuildConfig.DEBUG) {
//        val stackTrace = Thread.currentThread().stackTrace
//        val caller = if (stackTrace.size > 3) stackTrace[3] else null
//        Logd(TAG) { "${caller?.className}.${caller?.methodName} upsertBlk: ${entity.javaClass.simpleName}" }
//    }
//    stackTraceShort()
    return realm.writeBlocking {
        var result: T = entity
        if (entity.isManaged()) {
            result = findLatest(entity)?.let {
                block(it)
                it
            } ?: entity
        } else {
            try {
                result = copyToRealm(entity, UpdatePolicy.ALL).let {
                    block(it)
                    it
                }
            } catch (e: Exception) {
                Logs(TAG, e, "copyToRealm error")
//                showStackTrace()
            }
        }
        result
    }
}

fun <T : EmbeddedRealmObject> upsertBlkEmb(entity: T, block: MutableRealm.(T) -> Unit) : T {
//    stackTraceShort()
    return realm.writeBlocking {
        val result: T = findLatest(entity)?.let {
                block(it)
                it
            } ?: entity
        result
    }
}
