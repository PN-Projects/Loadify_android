package io.loadify.core.model.download

/** Room primary key of a download job; a value class so ids can't be mixed with other longs. */
@JvmInline
value class JobId(val value: Long)
