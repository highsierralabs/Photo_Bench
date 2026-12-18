package com.highsierralabs.photobench.contracts

import android.content.ClipData
import android.content.Intent
import android.net.Uri

/**
 * The chooser: ACTION_SEND for one, ACTION_SEND_MULTIPLE for several; EXTRA_STREAM, ClipData of every URI,
 * FLAG_GRANT_READ_URI_PERMISSION. uris must not be empty. Any thread.
 */
fun shareIntent(uris: List<Uri>, mimeType: String): Intent {
    require(uris.isNotEmpty()) { "shareIntent needs at least one URI" }
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    send.type = mimeType
    val clip = ClipData.newRawUri(null, uris[0])
    for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
    send.clipData = clip
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
