package io.github.temenossavant.lattice.nfc

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import io.github.temenossavant.lattice.core.emv.EmvCardData
import io.github.temenossavant.lattice.core.emv.EmvCardReader
import io.github.temenossavant.lattice.core.emv.EmvReadException
import java.io.IOException

sealed interface NfcReadResult {
    data class Card(val data: EmvCardData) : NfcReadResult
    data class Failed(val message: String) : NfcReadResult
}

/**
 * Uses Android reader mode to talk to a physical contactless card held against the phone.
 * Read-only: it asks for the same public records a shop terminal reads.
 */
class NfcCardReader(private val activity: Activity) {
    private val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(activity)

    val isSupported: Boolean get() = adapter != null
    val isEnabled: Boolean get() = adapter?.isEnabled == true

    fun start(onResult: (NfcReadResult) -> Unit) {
        val a = adapter ?: return onResult(NfcReadResult.Failed("This phone doesn't have NFC."))
        if (!a.isEnabled) return onResult(NfcReadResult.Failed("NFC is turned off. Turn it on in Android settings."))
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        a.enableReaderMode(activity, { tag ->
            val result = IsoDep.get(tag)?.let { iso ->
                try {
                    iso.connect()
                    iso.timeout = 5000
                    NfcReadResult.Card(EmvCardReader({ cmd -> iso.transceive(cmd) }).read())
                } catch (e: EmvReadException) {
                    NfcReadResult.Failed(e.message ?: "Couldn't read this card.")
                } catch (e: IOException) {
                    NfcReadResult.Failed("Lost contact with the card. Hold it still against the phone and try again.")
                } catch (e: Exception) {
                    NfcReadResult.Failed("Couldn't read this card.")
                } finally {
                    runCatching { iso.close() }
                }
            } ?: NfcReadResult.Failed("That isn't a contactless payment card.")
            activity.runOnUiThread { onResult(result) }
        }, flags, null)
    }

    fun stop() {
        runCatching { adapter?.disableReaderMode(activity) }
    }
}
