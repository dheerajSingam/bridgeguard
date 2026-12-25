import Shared
func exercise(_ transaction: Transaction) {
    transaction.commit(command: "write") { value, error in
        _ = value
        _ = error
    }
}
