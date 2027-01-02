package com.metrolist.shared.state

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.isDatabaseReadFailure
import com.metrolist.shared.youtube.logging.YtLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

internal fun <T> Flow<T>.keepLastOnDatabaseFailure(): Flow<T> =
    catch { error ->
        if (!error.isDatabaseReadFailure()) throw error
        // An empty result would mark every download or listened episode as missing.
        YtLogger.e("DatabaseIndicators", "Could not refresh library indicators", error)
    }
