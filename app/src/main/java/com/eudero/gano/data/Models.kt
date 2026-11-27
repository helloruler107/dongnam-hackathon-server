package com.eudero.gano.data

data class Post(
    val id: String, val lat: Double, val lon: Double, val type: String /* person | warn | ask */,
    val road: String, val author: String, val text: String, val img: String, val created: Long,
    val local: Boolean = false, val synced: Boolean = true
) { val warn get() = type != "person" }

class Node(val lat: Double, val lon: Double, val signal: Boolean)
