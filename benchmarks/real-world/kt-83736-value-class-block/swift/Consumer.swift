import Shared
func exercise(_ lookup: Lookup) {
    lookup.apply(mapper: { _, _ in "mapped" })
}
