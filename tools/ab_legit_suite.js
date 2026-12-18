// Legitimate-player negative suite. A mineflayer bot performs ordinary, human-plausible actions while
// AntiBaritone records. The suite fails if ANY detector produces a strike or a score above zero.
//
// It covers the known traps:
//  - long straight walking without mouse movement (the AutoWalk false positive),
//  - walking with small mouse movement,
//  - mining blocks with the crosshair on the visible face centre,
//  - placing blocks with the crosshair on the face centre,
//  - strafing, diagonal movement, sprint jumping,
//  - digging straight down.
const mineflayer = require('mineflayer');
const Vec3 = require('vec3');
const net = require('net');

const HOST = process.env.AB_HOST || '127.0.0.1';
const PORT = Number(process.env.AB_PORT || 25612);
const RCON_PORT = Number(process.env.AB_RCON_PORT || 25613);
const RCON_PASS = process.env.AB_RCON_PASS || 'abtest';
const VERSION = process.env.AB_VERSION || '1.21.11';
const NAME = 'LegitSuite';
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

async function main() {
    await rcon('forceload add -64 -64 64 64');
    const commands = ['time set day', 'weather clear', 'difficulty peaceful'];
    for (let x = -6; x <= 12; x++) {
        for (let z = -6; z <= 20; z++) {
            commands.push(`setblock ${x} ${GROUND} ${z} grass_block`);
            commands.push(`setblock ${x} ${GROUND + 1} ${z} air`);
            commands.push(`setblock ${x} ${GROUND + 2} ${z} air`);
        }
    }
    for (const [x, z] of [[2, 2], [2, 3], [3, 2], [4, 2], [2, 4], [3, 3]]) {
        commands.push(`setblock ${x} ${GROUND + 1} ${z} stone`);
    }
    for (const z of [8, 9, 10, 11]) {
        commands.push(`setblock 1 ${GROUND} ${z} stone`);
        commands.push(`setblock 2 ${GROUND} ${z} air`);
    }
    for (const command of commands) {
        await rcon(command);
    }

    const bot = mineflayer.createBot({ host: HOST, port: PORT, username: NAME, version: VERSION, auth: 'offline' });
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

    // 1. Long straight walk without touching the mouse.
    bot.setControlState('forward', true);
    await sleep(4000);
    bot.setControlState('forward', false);
    await sleep(300);

    // 2. Walk with small mouse movement (yaw only), like a player looking around.
    bot.setControlState('forward', true);
    for (let i = 0; i < 16; i++) {
        await bot.look(bot.entity.yaw + 0.03, 0.08, true);
        await sleep(180);
    }
    bot.setControlState('forward', false);

    // 3. Diagonal strafing and a sprint jump.
    bot.setControlState('forward', true);
    bot.setControlState('right', true);
    await sleep(1200);
    bot.setControlState('right', false);
    bot.setControlState('sprint', true);
    bot.setControlState('jump', true);
    await sleep(150);
    bot.setControlState('jump', false);
    await sleep(900);
    bot.setControlState('sprint', false);
    bot.setControlState('forward', false);

    // 4. Mine blocks with the crosshair on the visible face centre.
    await rcon(`tp ${NAME} 0.5 ${GROUND + 1} 1.0`);
    await sleep(300);
    for (const [x, z] of [[2, 2], [2, 3], [3, 2], [4, 2], [2, 4], [3, 3]]) {
        const block = bot.blockAt(new Vec3(x, GROUND + 1, z));
        if (!block || block.name === 'air') continue;
        // The player stands north of these blocks, so they see the north face.
        try {
            await bot.dig(block, true, new Vec3(0, 0, -1));
        } catch (error) {
            console.log('dig failed', error.message);
        }
    }

    // 5. Place blocks with the crosshair on the face centre (y = 0.5).
    await rcon(`tp ${NAME} 3.5 ${GROUND + 1} 9.5`);
    await sleep(300);
    const stone = bot.inventory.items().find((item) => item.name === 'stone');
    if (stone) await bot.equip(stone, 'hand');
    for (const z of [8, 9, 10, 11]) {
        const support = bot.blockAt(new Vec3(1, GROUND, z));
        if (!support) continue;
        try {
            await bot._genericPlace(support, new Vec3(1, 0, 0), {
                delta: new Vec3(1.0, 0.5, 0.5),
                forceLook: true
            });
            await sleep(250);
        } catch (error) {
            console.log('place failed', error.message);
        }
    }

    // 6. Dig straight down once.
    const below = bot.blockAt(new Vec3(Math.floor(bot.entity.position.x), GROUND, Math.floor(bot.entity.position.z)));
    if (below && below.name !== 'air') {
        try {
            await bot.dig(below, true, new Vec3(0, 1, 0));
        } catch (error) {
            console.log('down dig failed', error.message);
        }
    }

    await sleep(500);
    await rcon(`antibaritone record ${NAME} 1`);
    const stats = (await rcon(`antibaritone stats ${NAME}`)).replace(/§./g, '');
    console.log('STATS', stats);
    await rcon('forceload remove -64 -64 64 64');
    bot.quit();
    await sleep(400);

    if (!/score 0\.00/.test(stats)) {
        console.error('NEGATIVE_SUITE_FAILED');
        process.exit(2);
    }
    console.log('NEGATIVE_SUITE_PASSED');
}

main().then(() => process.exit(0)).catch((error) => {
    console.error(error);
    process.exit(1);
});