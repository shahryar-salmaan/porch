package com.porch.app.data

import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.PostgrestQueryBuilder
import io.github.jan.supabase.postgrest.query.request.SelectRequestBuilder
import io.github.jan.supabase.postgrest.result.PostgrestResult

// Only for reads where the model defaults missing fields to the same value as null.
// An older PostgREST may reject the media type. Keep every filter on the retry.
internal suspend fun PostgrestQueryBuilder.compactRows(
    columns: Columns = Columns.ALL,
    request: SelectRequestBuilder.() -> Unit,
): PostgrestResult {
    if (ViewAs.on) return select(columns, request)
    return try {
        select(columns) { request(); stripNulls() }
    } catch (e: PostgrestRestException) {
        if (e.code != "PGRST107") throw e
        select(columns, request)
    }
}
