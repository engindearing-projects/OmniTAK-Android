package soy.engindearing.omnitak.mobile.domain

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import soy.engindearing.omnitak.mobile.data.CotXml
import soy.engindearing.omnitak.mobile.data.FileShareXml
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Files teammates offer this phone through a TAK server (`b-f-t-r`): who sent what, waiting for the
 * person to accept or decline. Accepting fetches the file from the server the offer came from, by
 * its SHA-256 (`/Marti/sync/content?hash=`), never from the address the offer names, so an offer
 * can't send the phone to a host of the sender's choosing; the file is kept only if it matches the
 * hash and size offered, then imported as a data package. When the sender asked for an answer
 * (`ackrequest`), it gets ATAK's (`b-f-t-a`), through the same server. The answers to files this
 * phone offered come out of [answers].
 */
class FileShareInbox(
    private val scope: CoroutineScope,
    private val fetch: suspend (serverId: String, sha256: String, size: Long, dest: File) -> FetchOutcome,
    private val importPackage: suspend (file: File, offer: Offer) -> ImportOutcome,
    private val send: suspend (xml: String, serverId: String) -> Boolean,
    private val selfUid: suspend () -> String,
    /** Where this phone is (lat, lon, hae), for the answer's point; null when it doesn't know. */
    private val position: () -> Triple<Double, Double, Double>?,
    /** A contact's callsign as its own reports give it, to address the answer by. */
    private val callsignFor: (uid: String) -> String?,
    private val workDir: () -> File,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    sealed interface ImportOutcome {
        /** Imported as the data package [packageId] ([DataPackages]). */
        data class Imported(val packageId: String) : ImportOutcome
        data class Failed(val reason: String) : ImportOutcome
    }

    sealed interface State {
        data object Offered : State
        data object Downloading : State
        data class Imported(val packageId: String) : State
        data class Failed(val reason: String) : State
    }

    data class Offer(
        val id: String,
        val request: FileShareXml.Request,
        val serverId: String,
        val serverName: String,
        val receivedAtMs: Long,
        val state: State,
    )

    /** What someone this phone sent a file to answered. */
    data class Answer(val callsign: String, val name: String, val success: Boolean, val reason: String)

    /** Offers this phone made, by the uid their answer comes under: (callsign, file name). */
    private val offeredByAck = ConcurrentHashMap<String, Pair<String, String>>()
    private val _answers = MutableSharedFlow<Answer>(extraBufferCapacity = 32)

    /** Answers to the files this phone offered, as they come. */
    val answers: SharedFlow<Answer> = _answers.asSharedFlow()

    private val _offers = MutableStateFlow<List<Offer>>(emptyList())
    /** Offers not yet dismissed, oldest first. */
    val offers: StateFlow<List<Offer>> = _offers.asStateFlow()

    /**
     * A `b-f-t-r` arrived from the server [serverId]. An offer of the same file from the same sender
     * through the same server that is still waiting or downloading isn't listed twice.
     */
    fun receive(request: FileShareXml.Request, serverId: String, serverName: String) {
        _offers.update { list ->
            val pending = list.any {
                it.serverId == serverId && it.request.sha256 == request.sha256 &&
                    it.request.senderUid == request.senderUid &&
                    (it.state == State.Offered || it.state == State.Downloading)
            }
            val waiting = list.filter { it.state == State.Offered }
            val full = waiting.size >= MAX_WAITING || waiting.count { it.request.senderUid == request.senderUid } >= MAX_WAITING_PER_SENDER
            if (pending || full) list
            else list + Offer(UUID.randomUUID().toString(), request, serverId, serverName, now(), State.Offered)
        }
    }

    /** Fetch the offered file, check it, import it, and answer the sender. */
    fun accept(id: String) {
        val offer = take(id, State.Offered, State.Downloading) ?: return
        scope.launch(io) {
            val dest = File(workDir(), "fileshare-${offer.id}.zip")
            val outcome = runCatching { fetch(offer.serverId, offer.request.sha256, offer.request.sizeInBytes, dest) }
                .getOrElse { FetchOutcome.Failed(it.message ?: it.javaClass.simpleName) }
            val state = try {
                when (outcome) {
                    is FetchOutcome.Failed -> State.Failed("It couldn't be downloaded: ${outcome.reason}")
                    is FetchOutcome.Ok -> when (val imported = importPackage(dest, offer)) {
                        is ImportOutcome.Imported -> State.Imported(imported.packageId)
                        is ImportOutcome.Failed -> State.Failed(imported.reason)
                    }
                }
            } finally {
                dest.delete()
            }
            set(offer.id, state)
            // ATAK answers success once the file is in, and failure when it can't be had
            // (commoncommo's "File transferred successfully" and "Unable to download").
            when (outcome) {
                is FetchOutcome.Ok -> answer(offer, success = true, reason = TRANSFERRED)
                is FetchOutcome.Failed -> answer(offer, success = false, reason = "$UNABLE: ${outcome.reason}")
            }
        }
    }

    /** Don't fetch it; the sender is told it was declined when they asked for an answer. */
    fun decline(id: String) {
        val offer = _offers.value.firstOrNull { it.id == id && it.state == State.Offered } ?: return
        _offers.update { list -> list.filterNot { it.id == id } }
        scope.launch(io) { answer(offer, success = false, reason = DECLINED) }
    }

    /** This phone offered [name] to [callsign], asking for an answer under [ackUid]. */
    fun sent(ackUid: String, callsign: String, name: String) {
        offeredByAck[ackUid] = callsign to name
    }

    /** An answer (b-f-t-a) came; one to an offer this phone made is passed on to [answers]. */
    fun answered(ack: FileShareXml.Ack) {
        val (callsign, name) = offeredByAck.remove(ack.ackUid) ?: return
        _answers.tryEmit(Answer(callsign, name, ack.success, ack.reason))
    }

    /** Take a finished offer off the list. */
    fun dismiss(id: String) {
        _offers.update { list -> list.filterNot { it.id == id && it.state != State.Downloading } }
    }

    private suspend fun answer(offer: Offer, success: Boolean, reason: String) {
        val ackUid = offer.request.ackUid ?: return
        val (lat, lon, hae) = position() ?: Triple(0.0, 0.0, CotXml.UNKNOWN_METERS)
        val xml = FileShareXml.buildAck(
            request = offer.request,
            selfUid = selfUid(),
            recipientCallsign = callsignFor(offer.request.senderUid) ?: offer.request.senderCallsign,
            success = success,
            reason = reason,
            lat = lat,
            lon = lon,
            hae = hae,
            nowMs = now(),
        )
        val sent = runCatching { send(xml, offer.serverId) }.getOrDefault(false)
        if (!sent) Log.w(TAG, "The answer to ${offer.request.senderCallsign}'s file share (ack $ackUid) wasn't sent")
    }

    /** Move offer [id] from [from] to [to]; the offer as it was, or null when it isn't in [from]. */
    private fun take(id: String, from: State, to: State): Offer? {
        var taken: Offer? = null
        _offers.update { list ->
            list.map { offer ->
                if (offer.id == id && offer.state == from) {
                    taken = offer
                    offer.copy(state = to)
                } else {
                    offer
                }
            }
        }
        return taken
    }

    private fun set(id: String, state: State) {
        _offers.update { list -> list.map { if (it.id == id) it.copy(state = state) else it } }
    }

    companion object {
        private const val TAG = "FileShareInbox"

        /** Offers waiting for an answer at once, in all and from one sender; more are ignored. */
        const val MAX_WAITING = 8
        const val MAX_WAITING_PER_SENDER = 3

        /** ATAK's own words for a file received (commoncommo MissionPackageManager). */
        const val TRANSFERRED = "File transferred successfully"

        /** ATAK's own words for a file it couldn't download. */
        const val UNABLE = "Unable to download"

        /**
         * The answer to a Decline. ATAK has no Decline: it takes every file it doesn't have yet,
         * unless file transfers are off, a refusal it answers as failed, "File transfers disabled"
         * (commoncommo MissionPackageManager). A Decline is answered the same way, in its own word.
         */
        const val DECLINED = "Declined"
    }
}
