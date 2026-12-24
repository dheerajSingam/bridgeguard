import Shared

func checkExistingUsage(service: UserService) {
    let user: User = service.getUser(id: "42")
    let _: String = user.id
    let _: User? = service.optionalUser(id: "missing")
    let _: String = service.visibleFeature()
    service.active = false
}
