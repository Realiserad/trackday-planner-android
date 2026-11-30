package org.stormhub.trackdayplanner.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.json.JSONException
import org.stormhub.trackdayplanner.R
import org.stormhub.trackdayplanner.sync.PatchException
import org.stormhub.trackdayplanner.sync.PatchbinException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Why talking to pr.pico.sh failed, to follow "Couldn't …:". */
@Composable
fun syncErrorText(e: Exception): String {
    val causes = generateSequence<Throwable>(e) { it.cause }.toList()
    return when {
        e is PatchbinException -> stringResource(R.string.sync_server_error, e.message.orEmpty())
        e is PatchException || e is JSONException -> stringResource(R.string.sync_bad_data, e.message.orEmpty())
        causes.any { it is SocketTimeoutException || it.message.orEmpty().contains("timeout", ignoreCase = true) } ->
            stringResource(R.string.sync_timeout)
        causes.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException } ->
            stringResource(R.string.sync_no_connection)
        else -> e.message ?: e.javaClass.simpleName
    }
}
