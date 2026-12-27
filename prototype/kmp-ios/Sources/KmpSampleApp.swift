import Shared
import SwiftUI

@main
struct KmpSampleApp: App {
  var body: some Scene {
    WindowGroup {
      CmpView()
        .ignoresSafeArea()
    }
  }
}

struct CmpView: UIViewControllerRepresentable {
  func makeUIViewController(context: Context) -> UIViewController {
    CmpViewControllerKt.cmpViewController()
  }

  func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
