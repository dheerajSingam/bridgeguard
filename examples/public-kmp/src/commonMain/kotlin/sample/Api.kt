@file:OptIn(kotlin.experimental.ExperimentalObjCName::class)

package sample

import kotlin.native.ObjCName

class Service {
    @ObjCName(name = "stable", swiftName = "read")
    fun load(): String = "baseline"
}
