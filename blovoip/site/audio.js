// Keep the graph at the device rate. BLOVOIP transports 20 ms of 16 kHz mono PCM.
const RATE = 16000
const BYTES = 640
class Voice extends AudioWorkletProcessor {
    constructor() {
        super()
        this.queue = []
        this.closed = false
        this.pos = this.used = 0
        this.inPhase = this.outPhase = 0
        this.sum = this.last = this.next = 0
        this.frame = new DataView(new ArrayBuffer(BYTES))
        this.port.onmessage = ({data}) => {
            if (data === null) { this.closed = true; return }
            if (data.byteLength !== BYTES) return
            if (this.queue.length >= 8) {
                this.queue.shift()
                this.pos = 0
            }
            this.queue.push(new DataView(data))
        }
    }

    read() {
        if (!this.queue.length) return 0
        const value = this.queue[0].getInt16(this.pos, true) / 32768
        this.pos += 2
        if (this.pos === BYTES) {
            this.queue.shift()
            this.pos = 0
        }
        return value
    }

    process(inputs, outputs) {
        if (this.closed) return false
        const input = inputs[0][0]
        const output = outputs[0][0]
        for (let i = 0; i < output.length; i++) {
            // Integer phase carries fractional samples across blocks, including at 44.1 kHz.
            this.outPhase += RATE
            while (this.outPhase >= sampleRate) {
                this.last = this.next
                this.next = this.read()
                this.outPhase -= sampleRate
            }
            output[i] = this.last + (this.next - this.last) * this.outPhase / sampleRate
            if (!input) continue
            // Average each capture interval, splitting boundary samples between frames.
            let weight = RATE
            while (weight > 0) {
                const take = Math.min(weight, sampleRate - this.inPhase)
                this.sum += input[i] * take
                this.inPhase += take
                weight -= take
                if (this.inPhase < sampleRate) break
                const value = Math.max(-1, Math.min(1, this.sum / sampleRate))
                this.frame.setInt16(this.used, Math.round(value * 32767), true)
                this.sum = this.inPhase = 0
                this.used += 2
                if (this.used === BYTES) {
                    this.port.postMessage(this.frame.buffer)
                    this.used = 0
                }
            }
        }
        return true
    }
}
registerProcessor('voice', Voice)
