import FirebaseAuth
import FirebaseAppCheck
import FirebaseCore
import GoogleSignIn
import UIKit

final class KriptaAppCheckProviderFactory: NSObject, AppCheckProviderFactory {
    func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
        #if targetEnvironment(simulator)
        return AppCheckDebugProvider(app: app)
        #else
        if #available(iOS 14.0, *) {
            return AppAttestProvider(app: app)
        } else {
            return DeviceCheckProvider(app: app)
        }
        #endif
    }
}

@MainActor
final class KriptaGoogleSignInBridge {
    static let shared = KriptaGoogleSignInBridge()

    private var observers: [NSObjectProtocol] = []

    private init() {}

    func install() {
        guard observers.isEmpty else { return }
        observers.append(
            NotificationCenter.default.addObserver(
                forName: Notification.Name("KriptaGoogleSignInRequested"),
                object: nil,
                queue: .main
            ) { [weak self] _ in
                Task { @MainActor in self?.signIn() }
            }
        )
        observers.append(
            NotificationCenter.default.addObserver(
                forName: Notification.Name("KriptaAppCheckTokenRequested"),
                object: nil,
                queue: .main
            ) { [weak self] _ in
                Task { @MainActor in self?.fetchAppCheckToken() }
            }
        )
        observers.append(
            NotificationCenter.default.addObserver(
                forName: Notification.Name("KriptaFirebaseIdTokenRequested"),
                object: nil,
                queue: .main
            ) { [weak self] _ in
                Task { @MainActor in self?.fetchFirebaseIdToken() }
            }
        )
        observers.append(
            NotificationCenter.default.addObserver(
                forName: Notification.Name("KriptaGoogleSignOutRequested"),
                object: nil,
                queue: .main
            ) { [weak self] _ in
                Task { @MainActor in self?.signOut() }
            }
        )
    }

    private func postResult(email: String? = nil, idToken: String? = nil, error: String? = nil) {
        var userInfo: [String: String] = [:]
        if let email { userInfo["email"] = email }
        if let idToken { userInfo["idToken"] = idToken }
        if let error { userInfo["error"] = error }
        NotificationCenter.default.post(
            name: Notification.Name("KriptaGoogleSignInCompleted"),
            object: nil,
            userInfo: userInfo
        )
    }

    private func presenter() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let window = scenes.flatMap(\.windows).first(where: \.isKeyWindow) else { return nil }
        var controller = window.rootViewController
        while let presented = controller?.presentedViewController {
            controller = presented
        }
        return controller
    }

    private func signIn() {
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else {
            postResult(error: "Add the Firebase Console GoogleService-Info.plist to the iOS app target.")
            return
        }
        guard let clientId = Bundle.main.object(forInfoDictionaryKey: "GIDClientID") as? String,
              !clientId.isEmpty,
              let presentingController = presenter() else {
            postResult(error: "Configure GIDClientID and the Google reversed client URL scheme in the iOS app.")
            return
        }

        if FirebaseApp.app() == nil {
            FirebaseApp.configure()
        }
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientId)
        GIDSignIn.sharedInstance.signIn(withPresenting: presentingController) { result, signInError in
            if let signInError {
                Task { @MainActor in self.postResult(error: signInError.localizedDescription) }
                return
            }
            guard let googleUser = result?.user,
                  let googleIdToken = googleUser.idToken?.tokenString else {
                Task { @MainActor in self.postResult(error: "Google did not return an ID token.") }
                return
            }
            let accessToken = googleUser.accessToken.tokenString
            let credential = GoogleAuthProvider.credential(
                withIDToken: googleIdToken,
                accessToken: accessToken
            )
            Auth.auth().signIn(with: credential) { authResult, authError in
                if let authError {
                    Task { @MainActor in self.postResult(error: authError.localizedDescription) }
                    return
                }
                guard let user = authResult?.user,
                      let email = user.email,
                      !email.isEmpty else {
                    Task { @MainActor in self.postResult(error: "Firebase did not return a verified Google email.") }
                    return
                }
                user.getIDToken { token, tokenError in
                    if let tokenError {
                        Task { @MainActor in self.postResult(error: tokenError.localizedDescription) }
                        return
                    }
                    guard let token, !token.isEmpty else {
                        Task { @MainActor in self.postResult(error: "Firebase did not return an ID token.") }
                        return
                    }
                    Task { @MainActor in self.postResult(email: email, idToken: token) }
                }
            }
        }
    }

    private func fetchFirebaseIdToken() {
        guard let user = Auth.auth().currentUser else {
            NotificationCenter.default.post(
                name: Notification.Name("KriptaFirebaseIdTokenCompleted"),
                object: nil,
                userInfo: ["error": "No authenticated Firebase user. Sign in again."]
            )
            return
        }
        user.getIDToken { token, error in
            Task { @MainActor in
                if let error {
                    NotificationCenter.default.post(
                        name: Notification.Name("KriptaFirebaseIdTokenCompleted"),
                        object: nil,
                        userInfo: ["error": error.localizedDescription]
                    )
                    return
                }
                guard let token, !token.isEmpty else {
                    NotificationCenter.default.post(
                        name: Notification.Name("KriptaFirebaseIdTokenCompleted"),
                        object: nil,
                        userInfo: ["error": "Firebase did not return a refreshed ID token."]
                    )
                    return
                }
                NotificationCenter.default.post(
                    name: Notification.Name("KriptaFirebaseIdTokenCompleted"),
                    object: nil,
                    userInfo: ["idToken": token]
                )
            }
        }
    }

    private func fetchAppCheckToken() {
        guard FirebaseApp.app() != nil else {
            NotificationCenter.default.post(
                name: Notification.Name("KriptaAppCheckTokenCompleted"),
                object: nil,
                userInfo: ["error": "Firebase has not been configured."]
            )
            return
        }
        AppCheck.appCheck().token(forcingRefresh: false) { token, error in
            if let error {
                NotificationCenter.default.post(
                    name: Notification.Name("KriptaAppCheckTokenCompleted"),
                    object: nil,
                    userInfo: ["error": error.localizedDescription]
                )
                return
            }
            guard let token, !token.token.isEmpty else {
                NotificationCenter.default.post(
                    name: Notification.Name("KriptaAppCheckTokenCompleted"),
                    object: nil,
                    userInfo: ["error": "Firebase App Check did not return a token."]
                )
                return
            }
            NotificationCenter.default.post(
                name: Notification.Name("KriptaAppCheckTokenCompleted"),
                object: nil,
                userInfo: ["token": token.token]
            )
        }
    }

    private func signOut() {
        do {
            try Auth.auth().signOut()
            GIDSignIn.sharedInstance.signOut()
        } catch {
            // Local UI state is still cleared by the Compose caller. The next
            // authentication request must go through Firebase again.
        }
    }
}
