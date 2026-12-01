package io.github.temenossavant.lattice.core.assets

/**
 * Extension point for the optional crypto/Bitcoin support.
 *
 * Today the app only stores watch-only receive addresses
 * ([io.github.temenossavant.lattice.core.model.WalletItem.CryptoAddress]) and shows them as QR codes.
 * A future module could implement this interface, for example a Bitcoin wallet based on
 * bitcoinj or BDK, with its keys sealed by the same hybrid post-quantum vault.
 *
 * Nothing implements this yet. Signing keys must never leave the vault unencrypted.
 */
interface AssetProvider {
    val chainId: String
    val displayName: String

    /** Validate an address string for this chain. */
    fun isValidAddress(address: String): Boolean

    /** Balance lookups need network access, which the base app deliberately does not have. */
    suspend fun balance(address: String): String? = null
}
