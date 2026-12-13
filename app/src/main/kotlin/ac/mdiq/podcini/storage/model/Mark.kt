package ac.mdiq.podcini.storage.model

import io.github.xilinjia.krdb.types.EmbeddedRealmObject
import kotlinx.serialization.Serializable

class Mark : EmbeddedRealmObject {
    var timestamp: Long = 0     // milliseconds
    var note: String = ""

//    @Ignore
//    val title: String
//        get() = note.substringBefore('\n').trim().take(40)

    constructor() {}

    constructor(timestamp: Long, note: String = "") {
        this.timestamp = timestamp
        this.note = note
    }

    override fun toString(): String {
        return "Mark [start=$timestamp, note=$note]"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Mark

        if (timestamp != other.timestamp) return false
        if (note != other.note) return false

        return true
    }

    override fun hashCode(): Int {
        var result = timestamp.hashCode()
        result = 31 * result + note.hashCode()
        return result
    }
}

@Serializable
data class MarkDTO(
    var timestamp: Long = 0,
    var note: String = "",
)

fun Mark.toDTO() = MarkDTO(
    timestamp = this.timestamp,
    note = this.note
)

fun MarkDTO.toMark() = Mark(
    timestamp = this.timestamp,
    note = this.note
)
