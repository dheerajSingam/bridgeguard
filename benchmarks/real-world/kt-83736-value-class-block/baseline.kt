package benchmark.callbacks
import kotlin.jvm.JvmInline
@JvmInline value class RecordKey(val value: Long)
@JvmInline value class BatchKey(val value: Long)
class Lookup {
    fun apply(mapper: (recordKey: RecordKey?, batchKey: BatchKey?) -> Any) {}
}
