@file:OptIn(kotlin.experimental.ExperimentalObjCName::class)

package bridgeguard.mixed

import kotlin.native.ObjCName

data class Record(val id: String, val count: Int)
class Obsolete(val name: String)
class Constructible(val name: String) {
    constructor() : this("default")
}
class Box<T : Any>(val value: T)
class First {
    class Entry(val label: String) {
        fun detail(): String = label
    }
}
class Second {
    class Entry(val label: String) {
        fun detail(): String = label
    }
}
sealed class State {
    data class Ready(val record: Record) : State()
    data object Waiting : State()
}

enum class Mode { ACTIVE, INACTIVE }

interface Repository {
    fun find(id: String): Record
}
class RepositoryImpl : Repository {
    override fun find(id: String): Record = Record(id, 0)
}

interface Marked {
    fun marker(): String
}
open class Parent {
    fun inherited(): String = "parent"
}
class Child : Parent(), Marked {
    override fun marker(): String = "child"
}

fun topLevel(id: String): Record = Record(id, 1)
fun Record.decorated(): String = "record: " + id

class Service {
    companion object {
        fun defaultRecord(): Record = Record("default", 1)
    }
    val label: String = "stable"
    fun removeMe(): String = "present"
    fun read(): String = "present"
    fun explicit(): String = "present"
    fun _internalSpelling(): String = "exported"
    fun maybeRecord(): Record = Record("result", 1)
    fun number(): Int = 1
    fun items(): List<String> = listOf("one")
    fun boxed(): Box<String> = Box("one")
    fun callback(block: (Record) -> Unit) = block(Record("call", 1))
    suspend fun fetch(id: String): Record = Record(id, 1)
    suspend fun _hiddenLooking(id: String): Record = Record(id, 1)
    @Throws(IllegalArgumentException::class)
    fun throwsMe(): String = "ok"
    fun choose(value: String?): String = value ?: ""
    fun migrate(): String = "yes"
}
