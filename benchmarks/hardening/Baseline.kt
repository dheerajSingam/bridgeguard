@file:OptIn(kotlin.experimental.ExperimentalObjCName::class)

package bridgeguard.hardening

import kotlin.native.ObjCName

class Record(val name: String)
class Obsolete(val value: String)
class Box<T : Any>(val value: T)

interface Repository {
    fun find(id: String): Record
}

class Service {
    var enabled: Boolean = true
    val label: String = "label"
    fun removeMe(): String = "present"
    fun read(): String = "present"
    fun explicit(): String = "present"
    fun returnType(): String = "one"
    fun parameterType(value: String): String = value
    fun nonNullResult(): Record = Record("result")
    fun nullableResult(): Record? = null
    fun nullableParameter(value: String?): String = value ?: ""
    fun nonNullParameter(value: String): String = value
    fun choose(value: String?): String = value ?: ""
    fun boxed(): Box<String> = Box("value")
    fun collection(): List<String> = listOf("value")
}
