require "json"

package = JSON.parse(File.read(File.join(__dir__, "package.json")))

Pod::Spec.new do |s|
  s.name         = "DariReactNative"
  s.version      = package["version"]
  s.summary      = package["description"]
  s.homepage     = package["homepage"]
  s.license      = package["license"]
  s.authors      = package["author"]
  # Dari's Swift package targets iOS 16.
  s.platforms    = { :ios => "16.0" }
  s.source       = { :git => "https://github.com/easyhooon/dari.git", :tag => "react-native-dari-v#{s.version}" }

  s.source_files = "ios/**/*.{h,m,mm,swift}"
  s.private_header_files = "ios/**/*.h"
  s.swift_version = "5.9"

  # Dari ships only through SPM. Override the version with DARI_IOS_VERSION, e.g. a newer release.
  spm_dependency(s,
    url: "https://github.com/easyhooon/dari",
    requirement: { kind: "upToNextMajorVersion", minimumVersion: ENV["DARI_IOS_VERSION"] || "3.9.0" },
    products: ["Dari"]
  )

  install_modules_dependencies(s)
end
