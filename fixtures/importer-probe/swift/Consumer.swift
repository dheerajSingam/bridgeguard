import BridgeSample

func consumer(_ service: UserService) -> String {
    service.lookup(id: "123")
}
