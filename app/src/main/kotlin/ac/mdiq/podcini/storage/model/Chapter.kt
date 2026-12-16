package ac.mdiq.podcini.storage.model

import ac.mdiq.podcini.shared.ChapterIPC
import android.os.Parcelable
import io.github.xilinjia.krdb.types.EmbeddedRealmObject
import kotlinx.serialization.Serializable

class Chapter : EmbeddedRealmObject {
    var start: Long = 0     // milliseconds
    var title: String? = null
    var link: String? = null
    var imageUrl: String? = null

    var chapterId: String? = null   // ID from the chapter source, not the database ID.

    constructor() {}

    constructor(start: Long, title: String?, link: String?, imageUrl: String?) {
        this.start = start
        this.title = title
        this.link = link
        this.imageUrl = imageUrl
    }

    override fun toString(): String {
        return "ID3Chapter [title=$title, start=$start, url=$link]"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Chapter

        if (start != other.start) return false
        if (title != other.title) return false
        if (link != other.link) return false
        if (imageUrl != other.imageUrl) return false
        if (chapterId != other.chapterId) return false

        return true
    }

    override fun hashCode(): Int {
        var result = start.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + link.hashCode()
        result = 31 * result + imageUrl.hashCode()
        result = 31 * result + chapterId.hashCode()
        return result
    }
}
@Serializable
data class ChapterDTO(
    var start: Long = 0,     // milliseconds
    var title: String? = null,
    var link: String? = null,
    var imageUrl: String? = null,
)

fun ChapterDTO.toChapter(): Chapter {
    return Chapter(this.start, this.title, this.link, this.imageUrl)
}

fun Chapter.toDTO() = ChapterDTO(start = this.start, title = this.title, link = this.link, imageUrl = this.imageUrl)

fun ChapterIPC.toChapter(): Chapter {
    return Chapter(this.start, this.title, this.link, this.imageUrl)
}