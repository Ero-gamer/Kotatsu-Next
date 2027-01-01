package org.koitharu.kotatsu.core.network

import okio.IOException

/** A server error an inner interceptor has already turned into an exception, but which is still worth retrying. */
class TransientHttpException(message: String) : IOException(message)
