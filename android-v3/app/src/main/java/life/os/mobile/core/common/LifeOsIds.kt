package life.os.mobile.core.common

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()
