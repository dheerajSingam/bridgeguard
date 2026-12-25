package benchmark.database
class Transaction {
    suspend fun commit(command: String): String = command
}
