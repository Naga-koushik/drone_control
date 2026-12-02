package com.dronecontrol.mavlink

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * One decoded MAVLink frame (v1 or v2). [payload] is always zero-extended to the
 * message's full length when the message id is known, so decoders can read fixed offsets
 * even when the sender used MAVLink 2 trailing-zero truncation.
 */
class MavlinkPacket(
    val isV2: Boolean,
    val sequence: Int,
    val systemId: Int,
    val componentId: Int,
    val messageId: Int,
    val payload: ByteArray
) {
    fun payloadBuffer(): ByteBuffer = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
}

/**
 * MAVLink X.25 (CRC-16/MCRF4XX) checksum, as defined by the MAVLink specification.
 */
object MavlinkCrc {
    fun accumulate(byte: Int, crc: Int): Int {
        var tmp = (byte xor (crc and 0xFF)) and 0xFF
        tmp = (tmp xor (tmp shl 4)) and 0xFF
        return ((crc shr 8) xor (tmp shl 8) xor (tmp shl 3) xor (tmp shr 4)) and 0xFFFF
    }

    fun calculate(data: ByteArray, offset: Int, length: Int, crcExtra: Int): Int {
        var crc = 0xFFFF
        for (i in offset until offset + length) {
            crc = accumulate(data[i].toInt() and 0xFF, crc)
        }
        return accumulate(crcExtra and 0xFF, crc)
    }
}

/**
 * Builds outgoing MAVLink 2 frames.
 * Thread-safe: the sequence counter is synchronized so frames can be built from any coroutine.
 */
class MavlinkEncoder(
    private val systemId: Int = MavlinkIds.GCS_SYSTEM_ID,
    private val componentId: Int = MavlinkIds.GCS_COMPONENT_ID
) {
    private var sequence = 0

    @Synchronized
    private fun nextSequence(): Int {
        val seq = sequence
        sequence = (sequence + 1) and 0xFF
        return seq
    }

    fun encode(messageId: Int, payload: ByteArray): ByteArray {
        val spec = MavlinkMessageSpecs.forId(messageId)
            ?: throw IllegalArgumentException("Unknown MAVLink message id $messageId")

        // MAVLink 2: trailing zero bytes are truncated (at least one payload byte is kept).
        var length = payload.size
        while (length > 1 && payload[length - 1].toInt() == 0) length--

        val frame = ByteArray(10 + length + 2)
        frame[0] = MavlinkIds.STX_V2.toByte()
        frame[1] = length.toByte()
        frame[2] = 0 // incompat flags (unsigned)
        frame[3] = 0 // compat flags
        frame[4] = nextSequence().toByte()
        frame[5] = systemId.toByte()
        frame[6] = componentId.toByte()
        frame[7] = (messageId and 0xFF).toByte()
        frame[8] = ((messageId shr 8) and 0xFF).toByte()
        frame[9] = ((messageId shr 16) and 0xFF).toByte()
        System.arraycopy(payload, 0, frame, 10, length)

        val crc = MavlinkCrc.calculate(frame, 1, 9 + length, spec.crcExtra)
        frame[10 + length] = (crc and 0xFF).toByte()
        frame[11 + length] = ((crc shr 8) and 0xFF).toByte()
        return frame
    }
}

/**
 * Incremental stream parser for MAVLink v1 (0xFE) and v2 (0xFD) frames.
 * Feed it arbitrary byte chunks (UDP datagrams may split or merge frames); it resynchronises
 * on bad checksums. Messages whose id is not in [MavlinkMessageSpecs] are skipped because
 * their CRC cannot be validated. Not thread-safe: use from a single consumer.
 */
class MavlinkFrameParser {
    private val buffer = ByteArray(4096)
    private var size = 0

    var crcErrors = 0L
        private set

    fun feed(data: ByteArray, length: Int = data.size, onPacket: (MavlinkPacket) -> Unit) {
        var offset = 0
        while (offset < length) {
            val toCopy = minOf(length - offset, buffer.size - size)
            System.arraycopy(data, offset, buffer, size, toCopy)
            size += toCopy
            offset += toCopy
            drain(onPacket)
            if (size == buffer.size) {
                // Should never happen (max frame is 280 bytes) but never let the buffer wedge.
                shift(1)
            }
        }
    }

    private fun drain(onPacket: (MavlinkPacket) -> Unit) {
        while (true) {
            // Find a start-of-frame marker
            var start = 0
            while (start < size) {
                val b = buffer[start].toInt() and 0xFF
                if (b == MavlinkIds.STX_V2 || b == MavlinkIds.STX_V1) break
                start++
            }
            if (start > 0) shift(start)
            if (size < 2) return

            val isV2 = (buffer[0].toInt() and 0xFF) == MavlinkIds.STX_V2
            val payloadLen = buffer[1].toInt() and 0xFF
            val headerLen = if (isV2) 10 else 6
            if (size < headerLen) return

            val incompatFlags = if (isV2) buffer[2].toInt() and 0xFF else 0
            val signatureLen = if (isV2 && (incompatFlags and 0x01) != 0) 13 else 0
            val frameLen = headerLen + payloadLen + 2 + signatureLen
            if (size < frameLen) return

            val messageId = if (isV2) {
                (buffer[7].toInt() and 0xFF) or
                    ((buffer[8].toInt() and 0xFF) shl 8) or
                    ((buffer[9].toInt() and 0xFF) shl 16)
            } else {
                buffer[5].toInt() and 0xFF
            }

            val spec = MavlinkMessageSpecs.forId(messageId)
            if (spec == null) {
                // Unknown message: cannot verify CRC. Skip just the marker byte so a false
                // marker never swallows a real frame that follows it.
                shift(1)
                continue
            }

            val crcCalc = MavlinkCrc.calculate(buffer, 1, headerLen - 1 + payloadLen, spec.crcExtra)
            val crcRecv = (buffer[headerLen + payloadLen].toInt() and 0xFF) or
                ((buffer[headerLen + payloadLen + 1].toInt() and 0xFF) shl 8)
            if (crcCalc != crcRecv || (!isV2 && payloadLen != spec.length) || (isV2 && (incompatFlags and 0x01.inv()) != 0)) {
                crcErrors++
                shift(1)
                continue
            }

            val payload = ByteArray(maxOf(spec.length, payloadLen))
            System.arraycopy(buffer, headerLen, payload, 0, payloadLen)
            val packet = MavlinkPacket(
                isV2 = isV2,
                sequence = buffer[if (isV2) 4 else 2].toInt() and 0xFF,
                systemId = buffer[if (isV2) 5 else 3].toInt() and 0xFF,
                componentId = buffer[if (isV2) 6 else 4].toInt() and 0xFF,
                messageId = messageId,
                payload = payload
            )
            shift(frameLen)
            onPacket(packet)
        }
    }

    private fun shift(count: Int) {
        System.arraycopy(buffer, count, buffer, 0, size - count)
        size -= count
    }
}
