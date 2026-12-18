// Synthetic Baritone behaviour for end-to-end detector checks.
// The bot reproduces the exact geometric invariants documented in docs/research/antibaritone:
//  - mining with the crosshair on the block centre,
//  - traverse mining with pitch 26 degrees and a moving yaw while sprinting,
//  - placement against a horizontal face at local y = 0.25.
// It is NOT a Baritone client; it validates the packet -> detector pipeline. Real Baritone is tested
// separately with the client rig.
const mineflayer = require('mineflayer');
const Vec3 = require('vec3');
const net = require('net');

const HOST = process.env.AB_HOST || '127.0.0.1';
const PORT = Number(process.env.AB_PORT || 25612);
const RCON_PORT = Number(process.env.AB_RCON_PORT || 25613);
const RCON_PASS = process.env.AB_RCON_PASS || 'abtest';
const VERSION = process.env.AB_VERSION || '1.21.11';
const NAME = 'FakeBaritone';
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
let bot;

async function rawDig(block, center, samples) {
    const eye = bot.entity.position.offset(0, 1.62, 0);
    const dx = center.x - eye.x;
    const dy = center.y - eye.y;
    const dz = center.z - eye.z;
    const yaw = Math.atan2(-dx, -dz);
    const pitch = Math.atan2(dy, Math.hypot(dx, dz));
    bot._client.write('block_dig', { status: 0, location: block.position, face: 1, sequence: bot._nextSequence() });
    for (let i = 0; i < samples; i++) {
        await bot.look(yaw + i * 0.006, pitch, true);
        await sleep(45);
    }
    bot._client.write('block_dig', { status: 2, location: block.position, face: 1, sequence: bot._nextSequence() });
    await sleep(100);
}

async function rawDigAtPitch(block, centerZ, pitchDeg, samples) {
    const eye = bot.entity.position.offset(0, 1.62, 0);
    const yaw = Math.atan2(-(block.position.x + 0.5 - eye.x), -(centerZ - eye.z));
    const mineflayerPitch = (-pitchDeg * Math.PI) / 180;
    bot._client.write('block_dig', { status: 0, location: block.position, face: 1, sequence: bot._nextSequence() });
    for (let i = 0; i < samples; i++) {
        await bot.look(yaw + i * 0.006, mineflayerPitch, true);
        await sleep(45);
    }
    bot._client.write('block_dig', { status: 2, location: block.position, face: 1, sequence: bot._nextSequence() });
    await sleep(100);
}

async function main() {
    await rcon('forceload add -32 -32 32 32');
    const commands = [
        `gamerule sendCommandFeedback true`,
        `time set day`,
        `weather clear`,
        `difficulty peaceful`
    ];
    for (let x = -3; x <= 4; x++) {
        for (let z = -2; z <= 8; z++) {
            commands.push(`setblock ${x} ${GROUND} ${z} grass_block`);
            commands.push(`setblock ${x} ${GROUND + 1} ${z} air`);
            commands.push(`setblock ${x} ${GROUND + 2} ${z} air`);
            commands.push(`setblock ${x} ${GROUND + 3} ${z} air`);
        }
    }
    // Four isolated blocks with their centres reachable from the spawn point.
    for (const [x, z] of [[2, 2], [2, 3], [3, 2], [2, 1]]) {
        commands.push(`setblock ${x} ${GROUND + 1} ${z} stone`);
    }
    // A two-high wall at z = 4, three columns wide.
    for (const x of [-1, 0, 1]) {
        commands.push(`setblock ${x} ${GROUND + 1} 4 stone`);
        commands.push(`setblock ${x} ${GROUND + 2} 4 stone`);
    }
    for (const command of commands) {
        await rcon(command);
    }

    bot = mineflayer.createBot({ host: HOST, port: PORT, username: NAME, version: VERSION, auth: 'offline' });
    bot.on('kicked', (reason) => console.log('KICKED', JSON.stringify(reason)));
    bot.on('error', (error) => console.log('ERROR', error.message));
    await new Promise((resolve, reject) => {
        const timer = setTimeout(() => reject(new Error('spawn timeout')), 30000);
        bot.once('spawn', () => {
            clearTimeout(timer);
            resolve();
        });
    });

    await rcon(`gamemode survival ${NAME}`);
    await rcon(`tp ${NAME} 0.5 ${GROUND + 1} 0.5`);
    await rcon(`give ${NAME} diamond_pickaxe 1`);
    await rcon(`give ${NAME} stone 64`);
    await rcon(`antibaritone reset ${NAME}`);
    await rcon(`antibaritone record ${NAME} 300`);
    await sleep(400);

    await bot.look(0.0, 0.0, true);
    await sleep(150);
    // ---- block-aim: four blocks, crosshair exactly on the centre ----
    for (const [x, z] of [[2, 2], [2, 3], [3, 2], [2, 1]]) {
        const block = bot.blockAt(new Vec3(x, GROUND + 1, z));
        if (!block || block.name === 'air') {
            console.log('missing block', x, z);
            continue;
        }
        await rawDig(block, new Vec3(x + 0.5, GROUND + 1.5, z + 0.5), 2);
    }
    console.log('CHECK_AFTER_MINING', (await rcon(`antibaritone check ${NAME}`)).replace(/§./g, ''));
    // ---- traverse-pitch: head block via centre aim, feet block at exactly 26 degrees ----
    bot.setControlState('sprint', true);
    await sleep(250);
    for (const x of [-1, 0, 1]) {
        const eye = bot.entity.position.offset(0, 1.62, 0);
        const head = bot.blockAt(new Vec3(x, GROUND + 2, 4));
        if (head && head.name !== 'air') {
            await rawDig(head, new Vec3(x + 0.5, GROUND + 2.5, 4.5), 14);
        }
        const feet = bot.blockAt(new Vec3(x, GROUND + 1, 4));
        if (feet && feet.name !== 'air') {
            await rawDigAtPitch(feet, 4.5, 26, 12);
        }
    }
    bot.setControlState('sprint', false);
    console.log('CHECK_AFTER_TRAVERSE', (await rcon(`antibaritone check ${NAME}`)).replace(/§./g, ''));
    // ---- placement-aim: local y = 0.25 on the east faces of four supports ----
    for (const z of [6, 7, 8, 9]) {
        await rcon(`setblock 1 ${GROUND} ${z} stone`);
        await rcon(`setblock 2 ${GROUND} ${z} air`);
    }
    await rcon(`tp ${NAME} 3.5 ${GROUND + 1} 7.5`);
    await sleep(300);
    const stone = bot.inventory.items().find((item) => item.name === 'stone');
    if (stone) {
        await bot.equip(stone, 'hand');
    }
    let placed = 0;
    for (const z of [6, 7, 8, 9]) {
        const support = bot.blockAt(new Vec3(1, GROUND, z));
        if (!support) continue;
        try {
            await bot._genericPlace(support, new Vec3(1, 0, 0), {
                delta: new Vec3(1.0, 0.25, 0.5),
                forceLook: true
            });
            placed++;
            await sleep(300);
        } catch (error) {
            console.log('place failed', error.message);
        }
    }
    console.log('PLACED', placed);
    console.log('CHECK_AFTER_PLACES', (await rcon(`antibaritone check ${NAME}`)).replace(/§./g, ''));
    console.log('STATS', (await rcon(`antibaritone stats ${NAME}`)).replace(/§./g, ''));
    await rcon(`antibaritone record ${NAME} 1`);
    await rcon('forceload remove -32 -32 32 32');
    bot.quit();
    await sleep(400);
}


main().then(() => process.exit(0)).catch((error) => {
    console.error(error);
    process.exit(1);
});