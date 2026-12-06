package com.offsec.nhterm.dolphy_core.nfc.db


data class NfcScanEntity(
    val id: Long = 0,
    val scannedAtMillis: Long,
    val uidHex: String,
    val type: String,
    val techListCsv: String,
    val writable: Boolean?,
    val maxSizeBytes: Int?,
    val ndefRecordType: String?,
    val ndefContent: String?,
    val ndefHex: String?,
    val ntagType: String?,
    val isReadOnly: Boolean?,
    val passwordProtectionSupported: Boolean?,
    val passwordProtectionEnabled: Boolean?,
    val analysisVerdict: String,
    val emvDetected: Boolean,
    val emvInfo: String?,
)


