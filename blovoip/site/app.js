const $ = id => document.getElementById(id)
const show = (id, value) => $(id).hidden = !value
const text = (id, value) => $(id).textContent = value
const notice = message => text('notice', message)
const list = raw => raw ? raw.split(',') : []
let socket, ctx, voice, stream, source, muted, username, nonce, state, deadline, ring
let dialed, cardName, accepted
const active = () => state === 'direct' || state === 'room'
text('host', location.host)

function send(message) {
    if (socket?.readyState !== WebSocket.OPEN) return
    if (typeof message === 'string') {
        if (message.startsWith('call ') || message.startsWith('dial ')) {
            if (state !== 'idle') return
            dialed = message.split(' ').pop().toLowerCase()
        }
        if (message === 'leave') dialed = accepted = null
    }
    socket.send(message)
}
function meter(id, buffer) {
    const pcm = new DataView(buffer)
    let peak = 0
    for (let i = 0; i < pcm.byteLength; i += 2) peak = Math.max(peak, Math.abs(pcm.getInt16(i, true)))
    $(id).value = Math.max($(id).value, Math.sqrt(peak / 32768))
}
setInterval(() => {
    for (const id of ['tx','rx']) $(id).value *= .5
}, 120)
function releaseDevices() {
    clearInterval(ring)
    stream?.getTracks().forEach(track => track.stop())
    source?.disconnect()
    voice?.disconnect()
    voice?.port.postMessage(null)
    voice?.port.close()
    stream = voice = source = null
    $('tx').value = $('rx').value = 0
}
function stopAudio() {
    releaseDevices()
    show('audioStatus', false)
    text('timer', '')
    text('members', '')
}
let micId = ''
async function listInputs(node) {
    if (!node || !navigator.mediaDevices?.enumerateDevices) return
    try {
        const devices = await navigator.mediaDevices.enumerateDevices()
        if (voice !== node) return
        const options = [new Option('System default', '')]
        for (const device of devices) {
            if (device.kind !== 'audioinput' || !device.deviceId || device.deviceId === 'default') continue
            options.push(new Option(device.label || 'Microphone ' + options.length, device.deviceId))
        }
        if (!options.some(option => option.value === micId)) options.push(new Option('Saved mic unavailable', micId))
        $('device').replaceChildren(...options)
        $('device').value = micId
    } catch { /* The system default remains available without device enumeration. */ }
}
navigator.mediaDevices?.addEventListener?.('devicechange', () => listInputs(voice))
$('device').onchange = () => {
    if (!active()) return
    micId = $('device').value
    try { localStorage.setItem('blovoip-mic', micId) } catch {}
    ctx.resume().catch(() => {})
    startAudio()
}
async function startAudio() {
    releaseDevices()
    show('audioStatus', true)
    text('audioMessage', 'Waiting for microphone…')
    const node = voice = new AudioWorkletNode(ctx, 'voice', {outputChannelCount:[1]})
    node.onprocessorerror = () => {
        if (voice === node) text('audioMessage', 'Audio stopped. Restart audio to reconnect.')
    }
    node.connect(ctx.destination)
    text('mute', muted ? 'Unmute' : 'Mute')
    node.port.onmessage = ({data}) => {
        if (voice === node && !muted && socket.bufferedAmount < 6400) {
            meter('tx', data)
            send(data)
        }
    }
    try {
        const mic = await navigator.mediaDevices.getUserMedia({audio:{
            ...(micId ? {deviceId: {exact: micId}} : {}),
            channelCount:1, echoCancellation:true, noiseSuppression:true
        }})
        if (voice !== node) return mic.getTracks().forEach(t => t.stop())
        stream = mic
        for (const track of mic.getTracks()) {
            track.enabled = !muted
            track.onended = () => {
                if (voice === node) text('audioMessage', 'Microphone disconnected. Restart audio.')
            }
        }
        source = ctx.createMediaStreamSource(stream)
        source.connect(node)
        text('audioMessage', ctx.state === 'running' ? '' : 'Audio paused. Press Restart audio.')
    } catch (error) {
        if (voice !== node) return
        stream?.getTracks().forEach(t => t.stop())
        const reason = error.name === 'NotAllowedError' ? 'Allow microphone access' :
            error.name === 'NotFoundError' ? 'Connect a microphone' : 'Check your input device (' + error.name + ')'
        text('audioMessage', 'Listen only. ' + reason + ' and restart audio.')
    } finally {
        if (voice === node) listInputs(node)
    }
}
$('retry').onclick = () => {
    if (!active()) return
    ctx.resume().catch(() => text('audioMessage', 'Check your browser’s sound permissions.'))
    startAudio()
}
function chime() {
    const tone = ctx.createOscillator(), gain = ctx.createGain()
    gain.gain.value = .09
    gain.gain.exponentialRampToValueAtTime(.001, ctx.currentTime + .45)
    tone.frequency.value = 784
    tone.connect(gain).connect(ctx.destination)
    tone.start()
    tone.stop(ctx.currentTime + .45)
}
function row(parent, label, action, command) {
    const line = document.createElement('div')
    line.className = 'row'
    line.textContent = label
    if (action) {
        const button = document.createElement('button')
        button.textContent = action
        button.onclick = () => { ctx.resume(); notice(''); send(command) }
        line.append(button)
    }
    $(parent).append(line)
}
const phases = new Map(Object.entries({
    idle:'', incoming:'Incoming call', outgoing:'Ringing…', confirming:'Connecting…',
    waiting:'Connecting…', direct:'Direct call', room:'Group call'
}))
function receive({data}) {
    if (typeof data !== 'string') {
        if (voice && data.byteLength === 640) {
            meter('rx', data)
            voice.port.postMessage(data, [data])
        }
        return
    }
    const [op, arg, a, b] = data.split('|')
    switch (op) {
        case 'welcome':
            username = arg
            show('login', false)
            show('desk', true)
            $('token').value = ''
            return
        case 'timer': deadline = Date.now() + Number(arg)*1000; return
        case 'expired': return notice(arg === 'room' ? '30 minutes reached. Join the room again to continue.' : '10 minutes reached. Call again to continue.')
        case 'notice': case 'error': return notice(arg)
        case 'reply':
            if (arg !== nonce) return
            if (a !== 'accepted') notice(a)
            accepted = a === 'accepted' && state === 'outgoing' && dialed === cardName?.toLowerCase()
            return
        case 'card': nonce = arg; cardName = a; accepted = false; return
        case 'mix': return text('members', state === 'direct' ? '' : list(arg).map(item => item.split(':')[0]).join(', '))
        case 'calls': $('privacy').checked = a === 'friends'; return
        case 'social':
            text('me', username + ' · ' + arg)
            text('friends', '')
            for (const entry of list(b)) {
                const [code, name] = entry.split(':')
                row('friends', name + ' · ' + code, 'Accept', 'approve ' + code)
            }
            for (const entry of list(a)) {
                const [code, name, status] = entry.split(':')
                row('friends', name + ' · ' + status, status === 'idle' && 'Call', 'dial ' + code + ' ' + name)
            }
            return
    }
    if (!phases.has(op)) return
    if (op !== state) {
        if (op === 'confirming') {
            if (!accepted || state !== 'outgoing' || arg !== cardName || !nonce || !dialed) {
                send('leave')
                return
            }
            send('confirm ' + nonce)
            accepted = false
        }
        if (op === 'idle') dialed = nonce = accepted = null
        stopAudio()
        state = op
        show('lobby', op === 'idle')
        show('call', op !== 'idle')
        show('yes', op === 'incoming')
        text('yes', 'Answer')
        text('leave', active() ? 'Leave' : op === 'incoming' ? 'Decline' : 'Cancel')
        text('phase', phases.get(op))
        text('partner', arg)
        show('mute', active())
        if (op !== 'idle') notice('')
        if (op === 'incoming') {
            chime()
            ring = setInterval(chime, 1900)
        }
        if (active()) {
            muted = false
            startAudio()
            updateTime()
        }
    }
    text('people', a ? '' : 'Nobody else is available yet.')
    for (const name of list(a)) row('people', name, 'Call', 'call ' + name)
    text('rooms', b ? '' : 'No rooms available. Create one in Blocktime or ask for an invite.')
    for (const room of list(b)) {
        const [name, count, mode, owner, id] = room.split(':')
        row('rooms', name + ' · ' + count + ' online · ' + mode, 'Join', 'join ' + id + ' ' + name)
    }
}
function updateTime() {
    if (!active()) return
    const left = Math.max(0, Math.ceil((deadline - Date.now())/1000))
    text('timer', [Math.floor(left/60), left%60].map(n => String(n).padStart(2,'0')).join(':'))
}
setInterval(updateTime, 250)

$('signin').onsubmit = async event => {
    event.preventDefault()
    if (!window.isSecureContext || !navigator.mediaDevices) return notice('Open this site over HTTPS or localhost for voice.')
    $('connect').disabled = true
    notice('Connecting…')
    try {
        ctx = new AudioContext()
        ctx.onstatechange = () => {
            if (active() && ctx.state !== 'running') text('audioMessage', 'Audio paused. Press Restart audio.')
        }
        await ctx.resume()
        await ctx.audioWorklet.addModule('/audio.js?v=181')
        micId = localStorage.getItem("blovoip-mic") || ""
        let key = localStorage.getItem('blovoip-key')
        if (!/^[a-f0-9]{64}$/.test(key)) {
            key = Array.from(crypto.getRandomValues(new Uint8Array(32)), x => x.toString(16).padStart(2,'0')).join('')
            localStorage.setItem('blovoip-key', key)
        }
        socket = new WebSocket((location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/websocket')
        socket.binaryType = 'arraybuffer'
        socket.onopen = () => send(JSON.stringify({name:$('name').value, token:$('token').value, key}))
        socket.onmessage = receive
        socket.onclose = event => {
            stopAudio()
            ctx.close()
            state = null
            show('desk', false)
            show('login', true)
            $('connect').disabled = false
            notice(event.reason || 'Disconnected')
        }
        notice('')
    } catch {
        ctx?.close()
        $('connect').disabled = false
        notice('Could not start voice. Check browser audio and site storage permissions.')
    }
}
for (const [form, field, command] of [['dial','target','call'],['request','code','request']]) {
    $(form).onsubmit = event => {
        event.preventDefault()
        ctx.resume()
        notice('')
        send(command + ' ' + $(field).value)
    }
}
$('disconnect').onclick = () => socket.close()
$('privacy').onchange = () => send('privacy ' + ($('privacy').checked ? 'friends' : 'everyone'))
$('yes').onclick = () => {
    ctx.resume()
    if (state === 'incoming') send('accept ' + nonce)
}
$('leave').onclick = () => send(state === 'incoming' ? 'decline ' + nonce : 'leave')
$('mute').onclick = () => {
    muted = !muted
    stream?.getTracks().forEach(t => t.enabled = !muted)
    text('mute', muted ? 'Unmute' : 'Mute')
}
window.addEventListener('pagehide', () => socket?.close())
