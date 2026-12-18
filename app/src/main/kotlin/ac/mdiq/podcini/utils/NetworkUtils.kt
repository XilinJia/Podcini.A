package ac.mdiq.podcini.utils

import ac.mdiq.podcini.BuildConfig
import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.getAppContext
import ac.mdiq.podcini.R
import ac.mdiq.podcini.shared.PodciniHttpClient.documentKtor
import ac.mdiq.podcini.shared.PodciniHttpClient.mediaKtor
import ac.mdiq.podcini.storage.database.appPrefsFlow

import ac.mdiq.podcini.storage.database.upsert
import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import coil3.ImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import io.github.xilinjia.krdb.ext.toRealmSet
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.charset
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.toURI
import io.ktor.http.userAgent
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI

const val BROWSER_USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

const val PODCINI_USER_AGENT = "Podcini/${BuildConfig.VERSION_NAME} (+https://github.com/XilinJia/Podcini.A)"

@Suppress("EnumEntryName")
enum class MobileUpdateOptions(val res: Int) {
    feed_refresh(R.string.pref_mobileUpdate_refresh),
    episode_download(R.string.pref_mobileUpdate_episode_download),
    auto_download(R.string.pref_mobileUpdate_auto_download),
    streaming(R.string.pref_mobileUpdate_streaming),
    images(R.string.pref_mobileUpdate_images),
    sync(R.string.synchronization_pref);
}

@SuppressLint("StaticFieldLeak")
object NetworkUtils {
    private const val TAG = "NetworkUtils"

    private val REGEX_PATTERN_IP_ADDRESS = Regex("([0-9]{1,3}[\\.]){3}[0-9]{1,3}")

    var mobileAllowStreaming: Boolean
        get() = isAllowedOnMobile(MobileUpdateOptions.streaming.name)
        set(allow) {
            setAllowMobileFor(MobileUpdateOptions.streaming.name, allow)
        }

    private val mobileAllowAutoDownload: Boolean
        get() = isAllowedOnMobile(MobileUpdateOptions.auto_download.name)

    var mobileAllowFeedRefresh: Boolean
        get() = isAllowedOnMobile(MobileUpdateOptions.feed_refresh.name)
        set(allow) {
            setAllowMobileFor(MobileUpdateOptions.feed_refresh.name, allow)
        }

    val mobileAllowEpisodeDownload: Boolean
        get() = isAllowedOnMobile(MobileUpdateOptions.episode_download.name)

    val isImageDownloadAllowed: Boolean
        get() = isAllowedOnMobile(MobileUpdateOptions.images.name) || !networkMonitor.isNetworkRestricted

    val isStreamingAllowed: Boolean
        get() = mobileAllowStreaming || !networkMonitor.isNetworkRestricted

    val isFeedRefreshAllowed: Boolean
        get() = mobileAllowFeedRefresh || !networkMonitor.isNetworkRestricted

    fun isNetworkUrl(source: String?): Boolean {
        return !source.isNullOrBlank() && try {
            val url = Url(source)
            url.protocol == URLProtocol.HTTP || url.protocol == URLProtocol.HTTPS
        } catch (e: Exception) {
            false
        }
    }

    fun isAllowedOnMobile(type: String): Boolean {
        val defaultValue = HashSet<String>()
        defaultValue.add("images")
        val allowed = appPrefsFlow!!.value.mobileUpdateTypes
        return allowed.contains(type)
    }

    fun setAllowMobileFor(type: String, allow: Boolean) {
        val defaultValue = HashSet<String>()
        defaultValue.add("images")
        val getValueStringSet = appPrefsFlow!!.value.mobileUpdateTypes
        val allowed: MutableSet<String> = HashSet(getValueStringSet)
        if (allow) allowed.add(type)
        else allowed.remove(type)
        appIOScope.launch { upsert(appPrefsFlow!!.value) { it.mobileUpdateTypes = allowed.toRealmSet() } }
    }

    fun wasDownloadBlocked(throwable: Throwable?): Boolean {
        val message = throwable!!.message
        if (message != null) {
//            val pattern = Pattern.compile(REGEX_PATTERN_IP_ADDRESS)
//            val matcher = pattern.matcher(message)
//            if (matcher.find()) {
//                val ip = matcher.group()
//                return ip.startsWith("127.") || ip.startsWith("0.")
//            }
            val match = REGEX_PATTERN_IP_ADDRESS.find(message)
            return if (match != null) {
                val ip = match.value
                ip.startsWith("127.") || ip.startsWith("0.")
            } else { false }
        }
        if (throwable.cause != null) return wasDownloadBlocked(throwable.cause)
        return false
    }

//    suspend fun fetchHtmlSource(urlString: String): String = withContext(Dispatchers.IO) {
//        val url = try {
//            Url(urlString)
//        } catch (e: Exception) {
//            Loge(TAG, "fetchHtmlSource urlString invalid: $urlString")
//            return@withContext ""
//        }
//        documentKtor.get(url) { userAgent(PODCINI_USER_AGENT) }.bodyAsText()
//    }

    fun isMediaLink(link: String): Boolean {
        val MEDIA_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav", "mp4", "m4v", "mov", "webm")
        val path = link.substringBefore('?').substringBefore('#')
        return path.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS
    }

    fun limitDepth(html: String, baseUri: String, maxDepth: Int = 200): String {
        val doc = Ksoup.parse(html, baseUri)
        val tooDeep = ArrayList<Element>()
        val stack = ArrayDeque<Pair<Element, Int>>()
        stack.add(doc to 0)
        while (stack.isNotEmpty()) {
            val [element, depth] = stack.removeLast()
            if (depth > maxDepth) tooDeep.add(element)
            for (child in element.children()) stack.add(child to depth + 1)
        }
        for (i in tooDeep.indices.reversed()) tooDeep[i].unwrap()
        doc.outputSettings().prettyPrint(false)
        return doc.outerHtml()
    }

    private const val MAX_HTML_BYTES = 1_500_000   // tune as needed

    suspend fun fetchHtmlSource(urlString: String): String = withContext(Dispatchers.IO) {
        val url = try {
            Url(urlString)
        } catch (e: Exception) {
            Loge(TAG, "fetchHtmlSource urlString invalid: $urlString")
            return@withContext ""
        }
        // prepareGet + execute streams the body instead of loading it all first
        documentKtor.prepareGet(url) { userAgent(PODCINI_USER_AGENT) }.execute { response ->
            val type = response.contentType()
            if (type != null && !type.match(ContentType.Text.Html) && !type.match(ContentType.Application.Xml) && type.contentSubtype != "xhtml+xml") {
                Loge(TAG, "fetchHtmlSource not HTML ($type): $urlString")
                return@execute ""
            }
            // read one byte past the limit to detect oversized pages
            val bytes = response.bodyAsChannel().readRemaining(MAX_HTML_BYTES + 1L).readByteArray()
            if (bytes.size > MAX_HTML_BYTES) {
                Loge(TAG, "fetchHtmlSource page too large: $urlString")
                return@execute ""
            }
            String(bytes, response.charset() ?: Charsets.UTF_8)
        }
    }

    fun getURIFromRequestUrl(source: String): URI {
        // try without encoding the URI
        try { return URI(source)
        } catch (e: Exception) { Logs(TAG, e, "Source is not encoded, encoding now") }
        try { return Url(source).toURI()
        } catch (e: Exception) {
            Logs(TAG, e, "source: $source")
            throw IllegalArgumentException(e)
        }
    }

    fun getFinalRedirectedUrl(url: String): String {
        return try {
            val response = runBlocking { documentKtor.get(url) { userAgent(PODCINI_USER_AGENT) } }
            if (response.status.isSuccess()) response.call.request.url.toString() else url
        } catch (e: Exception) { url }
    }

//    private const val AP_SUBSCRIBE_DEEPLINK = "podcini.org/deeplink/subscribe"

    fun containsUrl(list: List<String>, url: String?): Boolean {
        for (item in list) if (urlEquals(item, url)) return true
        return false
    }

    fun urlEquals(string1: String?, string2: String?): Boolean {
        if (string1 == null || string2 == null) return false
        val url1 = runCatching { URLBuilder(string1) }.getOrNull() ?: return false
        val url2 = runCatching { URLBuilder(string2) }.getOrNull() ?: return false
        if (url1.host != url2.host) return false

        val pathSegments1 = normalizePathSegments(url1.pathSegments)
        val pathSegments2 = normalizePathSegments(url2.pathSegments)
        if (pathSegments1 != pathSegments2) return false

        if (url1.parameters.isEmpty()) return url2.parameters.isEmpty()
        return url1.parameters == url2.parameters
    }

    fun getLocalIpAddress(): String? {
//        try {
//            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
//            for (intf in interfaces) {
//                val addrs = intf.inetAddresses.toList()
//                for (addr in addrs) if (!addr.isLoopbackAddress && addr is Inet4Address) return addr.hostAddress
//            }
//        } catch (ex: Exception) { ex.printStackTrace() }
//        return null
        return NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress
    }

    private fun normalizePathSegments(input: List<String>): List<String> {
        val result: MutableList<String> = mutableListOf()
        for (string in input) if (string.isNotEmpty()) result.add(string.lowercase())
        return result
    }

    fun networkChangedDetected(isConnected: Boolean) {
//        if (networkMonitor.networkAllowAutoDownload) {
//            Logd(TAG) { "auto-dl network available, starting auto-download" }
//            if (appAttribs.dlCanceledWhenDisconnected) {
//                upsertBlk(appAttribs) { it.dlCanceledWhenDisconnected = false }
//                autodownload()
//            }
//        } else {
//            if (networkMonitor.isNetworkRestricted) {
//                Logt(TAG, "Device is no longer connected to Wi-Fi. Cancelling ongoing downloads")
//                upsertBlk(appAttribs) { it.dlCanceledWhenDisconnected = true }
//                EpisodeAdrDLManager.manager?.cancelAll()
//            }
//        }
    }

    val imageLoader by lazy { ImageLoader.Builder(getAppContext()).components { add(KtorNetworkFetcherFactory(httpClient = mediaKtor)) }.build() }

    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor() }

    private var nmJob: Job? = null

    fun monitorNetwork() {
        if (nmJob == null) nmJob = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            networkMonitor.networkFlow.collect { isConnected -> networkChangedDetected(isConnected) }
        }
    }

    fun cancelMonitorNetwork() {
        nmJob?.cancel()
        nmJob = null
    }

    class NetworkMonitor {
        private val connectivityManager = getAppContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        var isConnected: Boolean = true
            private set

        var isNetworkRestricted: Boolean = false
            private set

        var networkAllowAutoDownload: Boolean = false
            private set

        var isVpnOverWifi: Boolean = false
            private set

        val networkFlow: Flow<Boolean> = callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    isConnected = true
                    trySend(true)
                }
                override fun onLost(network: Network) {
                    isConnected = false
                    isNetworkRestricted = false
                    trySend(false)
                }
                override fun onCapabilitiesChanged(n: Network, nc: NetworkCapabilities) {
                    val connected = nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val isMetered = connectivityManager.isActiveNetworkMetered
                    val isCellular = nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    isNetworkRestricted = isMetered || isCellular
                    networkAllowAutoDownload = when {
                        nc == null -> false
                        nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) || mobileAllowAutoDownload
                        nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true
                        else -> mobileAllowAutoDownload || nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
                    }
                    isVpnOverWifi = (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
                    trySend(connected)
                }
            }
            connectivityManager.registerDefaultNetworkCallback(callback) //            trySend(false)
            trySend(connectivityManager.activeNetwork != null)
            awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
        }.distinctUntilChanged()
    }
}