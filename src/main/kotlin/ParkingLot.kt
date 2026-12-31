import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneId.SHORT_IDS
import kotlin.math.ceil

enum class SpotType(val hourlyRate: Int, val capacity: Int) {
    SMALL(20, 20), MEDIUM(40, 40), LARGE(60, 60)
}

enum class VehicleState {
    WAIT, PARKED
}

data class Vehicle(
    val plate: String,
    val type: SpotType,
)

data class Ticket(
    val vehicle: Vehicle,
    val entryTime: Long,
)

sealed interface AllotResult {
    data class Parked(val ticket: Ticket) : AllotResult
    data object Waiting : AllotResult
}

sealed interface HandlerResult {
    data object AlreadyExist: HandlerResult
    data object Waiting: HandlerResult
    data class Parked (val ticket: Ticket): HandlerResult
}

data class ExitResult(val fee: Int, val nextTicket: Ticket?)

interface SpotGroup {
    fun addToSpot(vehicle: Vehicle): AllotResult
    fun release(ticket: Ticket): ExitResult?
}

interface ParkingHandler {
    fun entry(vehicle: Vehicle): HandlerResult
    fun exit(ticket: Ticket): ExitResult?
}

// Not thread-safe on its own: ParkingHandlerImpl guards every call with its lock.
private class SpotGroupImpl(
    private val cap: Int,
    private val chargesCal: Charges,
    private val now: () -> Long = System::currentTimeMillis
) : SpotGroup {
    private val waitList = ArrayDeque<Vehicle>()
    private val parked = mutableSetOf<Ticket>()

    override fun addToSpot(vehicle: Vehicle): AllotResult {
        return if (parked.size < cap) {
            AllotResult.Parked(park(vehicle))
        } else {
            waitList.add(vehicle)
            AllotResult.Waiting
        }
    }

    override fun release(ticket: Ticket): ExitResult? {
        if (!parked.remove(ticket)) return null
        val nextTicket = waitList.removeFirstOrNull()?.let { park(it) }
        return ExitResult(chargesCal.getCharges(ticket), nextTicket)
    }

    private fun park(vehicle: Vehicle): Ticket {
        val ticket = Ticket(vehicle, now())
        parked.add(ticket)
        return ticket
    }
}

class ParkingHandlerImpl(
    now: () -> Long = System::currentTimeMillis,
    chargesCal: Charges,
) : ParkingHandler {
    private val map = mutableMapOf<String, Vehicle>()

    private val groups: Map<SpotType, SpotGroup> =
        SpotType.entries.associateWith { type -> SpotGroupImpl(type.capacity, chargesCal, now) }

    @Synchronized
    override fun entry(vehicle: Vehicle): HandlerResult {
        if(map.contains(vehicle.plate)) return HandlerResult.AlreadyExist

        when(val it = groups.getValue(vehicle.type).addToSpot(vehicle)) {
            is AllotResult.Parked -> {
                map.put(vehicle.plate, vehicle)
                return HandlerResult.Parked(it.ticket)
            }
            AllotResult.Waiting -> {
                map.put(vehicle.plate, vehicle)
                return HandlerResult.Waiting
            }
        }
    }

    @Synchronized
    override fun exit(ticket: Ticket): ExitResult? {
        val res = groups.getValue(ticket.vehicle.type).release(ticket)
        if(res != null) map.remove(ticket.vehicle.plate)
        return res
    }
}

interface Charges {
    fun getCharges(ticket: Ticket): Int
}

class ChargesImp(
    private val now: () -> Long,
) : Charges {
    override fun getCharges(ticket: Ticket): Int {
        return (feeFor(ticket.entryTime, ticket.vehicle.type.hourlyRate) * getMultiplier(ticket.entryTime, ZoneId.systemDefault())).toInt()
    }

    private fun feeFor(time: Long, rate: Int): Int {
        val hours = ceil((now() - time) / HOUR_MS).toInt()
        return hours * rate
    }

    private fun getMultiplier(time: Long, zone: ZoneId): Double {
        val day = Instant.ofEpochMilli(time).atZone(zone).dayOfWeek
        return if(day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) 1.5 else 1.toDouble()
    }

    private companion object {
        const val HOUR_MS = 60 * 60 * 1000.0   // Double, so the division keeps
    }
}