// swift-tools-version: 5.9
// Used by Flutter's Swift Package Manager integration (Flutter 3.24+). Dari ships only through SPM.
import PackageDescription

let package = Package(
    name: "dari_flutter",
    platforms: [.iOS("16.0")],
    products: [
        .library(name: "dari-flutter", targets: ["dari_flutter"]),
    ],
    dependencies: [
        // Minimum native SDK this release supports.
        .package(url: "https://github.com/easyhooon/dari", from: "3.9.0"),
    ],
    targets: [
        .target(
            name: "dari_flutter",
            dependencies: [.product(name: "Dari", package: "dari")]
        ),
    ]
)
