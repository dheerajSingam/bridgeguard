@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package bridgeguard.audit

import kotlin.native.ShouldRefineInSwift

data class Order(val _id: String)
class Model(val __typename: String)
interface _Marker
class Marked : _Marker
class Service {
    val label: String = "stable"
    var _mutable: String = "value"
    fun find(_id: String): String = _id
    fun _hiddenReturn(): String = "value"
    fun _hiddenParameter(value: String): String = value
    fun _hiddenRemove(): String = "value"
    @ShouldRefineInSwift
    fun refined(value: String): String = value
    @ShouldRefineInSwift
    fun refinedNullable(): String = "value"
}
