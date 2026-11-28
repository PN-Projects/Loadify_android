package io.loadify.core.testing

import io.loadify.core.model.common.AppDispatchers
import kotlinx.coroutines.test.TestDispatcher

/** Routes every [AppDispatchers] role to one test dispatcher so virtual time controls all work. */
fun testAppDispatchers(dispatcher: TestDispatcher): AppDispatchers = AppDispatchers(
    main = dispatcher,
    default = dispatcher,
    io = dispatcher,
    engine = dispatcher,
)
