package io.loadify.core.algo.url

/** One `name[=value]` query component, still percent-encoded. */
data class QueryParam(val name: String, val value: String?)
