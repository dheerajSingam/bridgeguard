import Shared
import DependencyKit

func use(_ service: RecordService) -> String {
    let record: DependencyRecord = service.create(identifier: "sample")
    return service.read(record: record)
}
