package com.example.menu_app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

object Backend {

    const val FUNCTIONS_REGION = "us-central1"

    fun ensureConfigured() {
        // Use the real Firebase project.
    }

    fun auth(): FirebaseAuth =
        FirebaseAuth.getInstance()

    fun firestore(): FirebaseFirestore =
        FirebaseFirestore.getInstance()

    fun functions(): FirebaseFunctions =
        FirebaseFunctions.getInstance(FUNCTIONS_REGION)
}