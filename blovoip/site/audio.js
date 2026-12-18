// The context runs at 16 kHz. Let the browser resample the physical devices.
class Voice extends AudioWorkletProcessor {
    constructor() {
        super()
        this.queue = []
        this.closed = false
        this.pos = this.used = 0
        this.frame = new DataView(new ArrayBuffer(640))
        this.port.onmessage = ({data}) => {
            if (data === null) { this.closed = true; return }
            if (this.queue.length >= 8) {
                this.queue.shift()
                this.pos = 0
            }
            this.queue.push(new DataView(data))
        }
    }
    process(inputs, outputs) {
        if (this.closed) return false
        const input = inputs[0][0]
        const output = outputs[0][0]
        for (let i = 0; i < output.length; i++) {
            if (this.queue.length) {
                output[i] = this.queue[0].getInt16(this.pos, true) / 32768
                this.pos += 2
                if (this.pos === 640) {
                    this.queue.shift()
                    this.pos = 0
                }
            }
            if (input) {
                this.frame.setInt16(this.used, Math.max(-1, Math.min(1, input[i])) * 32767, true)
                this.used += 2
                if (this.used === 640) {
                    this.port.postMessage(this.frame.buffer)
                    this.used = 0
                }
            }
        }
        return true
    }
}
registerProcessor('voice', Voice)
