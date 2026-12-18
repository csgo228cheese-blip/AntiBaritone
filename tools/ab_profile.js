// Performance profiler for AntiBaritone. Spawns N mineflayer bots that walk, strafe and look around
// (no Baritone), samples `/antibaritone status` every 5 seconds and prints a CSV table:
// elapsed_s,sessions,evaluated,alerts,avg_us,tps,mspt
//
// Usage: node ab_profile.js [botCount] [seconds]
const mineflayer = require('mineflayer');
const net = require('net');

const HOST = process.env.AB_HOST || '127.0.0.1';
const PORT = Number(process.env.AB_PORT || 25612);
const RCON_PORT = Number(process.env.AB_RCON_PORT || 25613);
const RCON_PASS = process.env.AB_RCON_PASS || 'abtest';
const VERSION = process.env.AB_VERSION || '1.21.11';
const GROUND = -60;

function rcon(command, timeoutMs = 8000) {
    return new Promise((resolve, reject) => {
        const socket = net.createConnection({ host: HOST, port: RCON_PORT });
        let buffer = Buffer.alloc(0);
        const timer = setTimeout(() => {
            socket.destroy();
            reject(new Error('rcon timeout: ' + command));
        }, timeoutMs);
        const send = (reqId, type, body) => {
            const payload = Buffer.alloc(8 + Buffer.byteLength(body) + 2);
            payload.writeInt32LE(reqId, 0);
            payload.writeInt32LE(type, 4);
            payload.write(body, 8, 'utf8');
            const frame = Buffer.alloc(4 + payload.length);
            frame.writeInt32LE(payload.length, 0);
            payload.copy(frame, 4);
            socket.write(frame);
        };
        socket.on('connect', () => send(1, 3, RCON_PASS));
        socket.on('data', (chunk) => {
            buffer = Buffer.concat([buffer, chunk]);
            while (buffer.length >= 4) {
                const length = buffer.readInt32LE(0);
                if (buffer.length < 4 + length) break;
                const packet = buffer.subarray(4, 4 + length);
                buffer = buffer.subarray(4 + length);
                if (packet.readInt32LE(0) === 1) {
                    send(2, 2, command);
                    continue;
                }
                clearTimeout(timer);
                socket.end();
                resolve(packet.subarray(8, packet.length - 2).toString('utf8'));
            }
        });
        socket.on('error', (error) => {
            clearTimeout(timer);
            reject(error);
        });
    });
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function parseStatus(raw) {
    const plain = raw.replace(/\u00a7./g, '');
    const number = (pattern) => {
        const match = plain.match(pattern);
        return match ? Number(match[1]) : NaN;
    };
    return {
        sessions: number(/Sessions:\s*(\d+)/),
        evaluated: number(/evaluated:\s*(\d+)/),
        alerts: number(/alerts:\s*(\d+)/),
        avgUs: number(/avg evaluation:\s*(\d+)\s*us/),
        tps: number(/TPS\s*(\d+(?:\.\d+)?)/),
        mspt: number(/MSPT\s*(\d+(?:\.\d+)?)/),
    };
}

async function sample(elapsed) {
    const status = parseStatus(await rcon('antibaritone status'));
    console.log([elapsed, status.sessions, status.evaluated, status.alerts, status.avgUs, status.tps, status.mspt].join(','));
    return status;
}

async function main() {
    const count = Number(process.argv[2] || 10);
    const seconds = Number(process.argv[3] || 60);
    await rcon('forceload add -64 -64 64 64');
    await rcon(`fill -8 ${GROUND} -8 48 ${GROUND} 48 grass_block`);
    await rcon(`fill -8 ${GROUND + 1} -8 48 ${GROUND + 3} 48 air`);
    const bots = [];
    for (let i = 0; i < count; i++) {
        const bot = mineflayer.createBot({ host: HOST, port: PORT, username: `LoadBot${i}`, version: VERSION, auth: 'offline' });
        bot.on('error', () => {});
        bots.push(bot);
    }
    await sleep(4000);
    for (let i = 0; i < bots.length; i++) {
        const angle = (i / bots.length) * Math.PI * 2;
        await rcon(`tp LoadBot${i} ${12 + Math.cos(angle) * 6} ${GROUND + 1} ${12 + Math.sin(angle) * 6}`);
        bots[i].setControlState('forward', true);
    }
    console.log('elapsed_s,sessions,evaluated,alerts,avg_us,tps,mspt');
    const start = Date.now();
    let phase = 0;
    let nextSample = 0;
    while (Date.now() - start < seconds * 1000) {
        phase++;
        for (let i = 0; i < bots.length; i++) {
            const bot = bots[i];
            if (!bot.entity) continue;
            await bot.look(bot.entity.yaw + 0.05, 0.05, true).catch(() => {});
            bot.setControlState('right', phase % 4 === 0);
            bot.setControlState('sprint', phase % 6 === 0);
            bot.setControlState('forward', true);
        }
        const elapsed = (Date.now() - start) / 1000;
        if (elapsed >= nextSample) {
            await sample(Math.round(elapsed));
            nextSample += 5;
        }
        await sleep(200);
    }
    for (const bot of bots) {
        bot.setControlState('forward', false);
        bot.quit();
    }
    await sleep(1500);
    await rcon('forceload remove -64 -64 64 64');
    console.log('LOAD_DONE', count, seconds);
}

main().then(() => process.exit(0)).catch((error) => {
    console.error(error);
    process.exit(1);
});