package org.repoklin.appfront

object FirebaseConfig {
    const val API_KEY = "AIzaSyCvml-pYSR9hGNm0FPxxpb5dJQwvKPec2w"
    const val PROJECT_ID = "erudite-mission-l3x0l"
    const val AUTH_DOMAIN = "erudite-mission-l3x0l.firebaseapp.com"
    const val APP_ID = "1:951641718537:web:dbd5bd0f37a03c3e30ddd8"
    /** Public reCAPTCHA v3 site key registered for Firebase App Check Web. */
    const val APP_CHECK_RECAPTCHA_SITE_KEY = ""
    const val FIRESTORE_DATABASE_ID = "ai-studio-repoklin-fec0948d-7d46-4b77-a9dd-6061a19d57e6"

    fun firestoreDocumentUrl(collectionPath: String): String =
        "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/$FIRESTORE_DATABASE_ID/documents/$collectionPath"
}
