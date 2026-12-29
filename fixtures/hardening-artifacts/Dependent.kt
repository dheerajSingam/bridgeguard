@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package bridgeguard.dependency

import dependencykit.DependencyRecord

class RecordService {
    fun create(identifier: String): DependencyRecord = DependencyRecord(identifier)
    fun read(record: DependencyRecord): String = record.identifier
}
