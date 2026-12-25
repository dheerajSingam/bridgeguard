package benchmark.protocols
interface AddedResolver {
    fun resolve(identifier: String): String
}
interface ExistingResolver {
    fun resolve(identifier: String): Int
}
