package com.example.iptvserver

fun main(args: Array<String>) {
    val password = args.firstOrNull() ?: error("Usage: ./gradlew hashPassword --args='your-password'")
    require(password.isNotBlank()) { "Password must not be blank." }
    println(Hashing.bcryptHash(password))
}
