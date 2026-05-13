package xyz.human01.router.data

data class Enrollment(
    val token: String,
    val name: String,
    val socksPort: Int,
    val dashPort: Int,
    val users: Map<String, String>,
    val proxyHost: String,
    val proxySshPort: Int,
    val proxySshUser: String,
)
