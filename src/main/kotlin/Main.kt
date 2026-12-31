import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

fun square(n: Int): Int = n * n

fun main() = runBlocking {
    val squares = listOf(1, 2, 3).map { n ->
        async {
            delay(100)
            square(n)
        }
    }.awaitAll()

    println("Hello, Kotlin ${KotlinVersion.CURRENT}! Squares: $squares")
}
