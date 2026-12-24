@file:OptIn(
    kotlin.experimental.ExperimentalObjCName::class,
    kotlin.experimental.ExperimentalObjCRefinement::class
)

package bridgeguard.sample

import kotlin.native.HiddenFromObjC
import kotlin.native.ObjCName

class User(val id: String, var displayName: String?)

interface UserRepository {
    fun find(id: String): User?
}

enum class Region {
    NORTH, SOUTH
}

class UserService {
    var active: Boolean = true

    @ObjCName(swiftName = "lookupUser")
    fun getUser(id: String): User = User(id, null)

    fun optionalUser(id: String): User? = null

    fun visibleFeature(): String = "available"

    fun describe(value: String): String = value
    fun describe(number: Int): String = number.toString()
}

fun currentRegion(): Region = Region.NORTH
