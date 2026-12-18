const assert = require('node:assert/strict')
const fs = require('node:fs')
const vm = require('node:vm')
const script = fs.readFileSync('blovoip/site/audio.js','utf8')

for (const sampleRate of [16000, 44100, 48000, 96000]) {
    const frames = []
    let Voice
    vm.runInNewContext(script, {
        sampleRate,
        AudioWorkletProcessor: class {
            port = {postMessage: buffer => frames.push(buffer.slice(0))}
        },
        registerProcessor(name, processor) {
            assert.equal(name, 'voice')
            Voice = processor
        }
    })
    const node = new Voice()
    const block = new Float32Array(128)
    const out = new Float32Array(128)
    for (let i=0; i<sampleRate; i+=128) {
        const length = Math.min(128,sampleRate-i)
        for(let j=0;j<length;j++) block[j] = .5*Math.sin(2*Math.PI*400*(i+j)/sampleRate)
        node.process([[block]],[[out.subarray(0,length)]])
    }
    assert.equal(frames.length,50)
    let energy = 0, crossings = 0, previous = 0
    // Reproduce a receiving client with no microphone permission.
    for (const data of frames) {
        assert.equal(data.byteLength,640)
        node.port.onmessage({data})
        const samples = new Float32Array(sampleRate/50)
        node.process([[]],[[samples]])
        for(const value of samples) {
            if(value>0 && previous<=0) crossings++
            previous=value
            energy+=value*value
        }
    }
    assert.ok(Math.abs(400-crossings)<=1)
    assert.ok(Math.abs(energy/sampleRate-.125)<.01)
    node.port.onmessage({data:null})
    assert.equal(node.process([[]],[[out]]),false)
    console.log('Bidirectional PCM passed at', sampleRate)
}
