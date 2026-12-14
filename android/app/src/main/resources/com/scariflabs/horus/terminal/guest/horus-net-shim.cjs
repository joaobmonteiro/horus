// Horus: lets Node.js see the phone's network addresses.
//
// Android does not let an app list its network interfaces the way Linux
// programs do (a netlink bind is denied), so inside Horus
// os.networkInterfaces() throws "Unknown system error 13". Orca Server
// reads the list to tell LAN and Tailscale clients from public ones. Horus
// asks Android for the addresses instead and passes them in
// HORUS_NET_INTERFACES; this file, preloaded with `node --require`, answers
// with them only when Node's own call fails or finds nothing.
'use strict';

const os = require('os');

const real = os.networkInterfaces;

function netmask(family, prefix) {
  const bits = family === 'IPv4' ? 32 : 128;
  const size = family === 'IPv4' ? 8 : 16;
  const groups = [];
  for (let offset = 0; offset < bits; offset += size) {
    const ones = Math.max(0, Math.min(size, prefix - offset));
    const value = ones === 0 ? 0 : (2 ** size - 1) - (2 ** (size - ones) - 1);
    groups.push(family === 'IPv4' ? String(value) : value.toString(16));
  }
  if (family === 'IPv4') return groups.join('.');
  // The trailing zero groups are written "::", as Node prints them; a single
  // zero group stays "0" (RFC 5952).
  const firstZero = groups.indexOf('0');
  if (firstZero === -1 || firstZero === groups.length - 1) return groups.join(':');
  return `${groups.slice(0, firstZero).join(':')}::`;
}

function entry(address, prefix, internal) {
  const family = address.includes(':') ? 'IPv6' : 'IPv4';
  const result = {
    address,
    netmask: netmask(family, prefix),
    family,
    mac: '00:00:00:00:00:00',
    internal,
    cidr: `${address}/${prefix}`,
  };
  if (family === 'IPv6') result.scopeid = 0;
  return result;
}

function fromHorus() {
  const interfaces = {lo: [entry('127.0.0.1', 8, true), entry('::1', 128, true)]};
  let listed;
  try {
    listed = JSON.parse(process.env.HORUS_NET_INTERFACES || '[]');
  } catch {
    listed = [];
  }
  if (!Array.isArray(listed)) return interfaces;
  for (const item of listed) {
    if (item === null || typeof item !== 'object') continue;
    const {name, address, prefix} = item;
    if (typeof name !== 'string' || !/^[A-Za-z0-9_.:-]{1,32}$/.test(name) || name === 'lo') continue;
    if (typeof address !== 'string' || !/^[0-9A-Fa-f:.]{2,45}$/.test(address)) continue;
    const limit = address.includes(':') ? 128 : 32;
    if (!Number.isInteger(prefix) || prefix < 0 || prefix > limit) continue;
    // An own property even for names such as "constructor" or "__proto__".
    if (!Object.hasOwn(interfaces, name)) {
      Object.defineProperty(interfaces, name, {value: [], enumerable: true, writable: true, configurable: true});
    }
    interfaces[name].push(entry(address, prefix, false));
  }
  return interfaces;
}

os.networkInterfaces = function networkInterfaces() {
  try {
    const found = real.call(os);
    if (Object.keys(found).length > 0) return found;
  } catch {
    // Android denied the lookup; answer with what Horus was told.
  }
  return fromHorus();
};

// Keep `import {networkInterfaces} from 'node:os'` in step with the patch.
try {
  require('module').syncBuiltinESMExports();
} catch {
  // Older Node.js: CommonJS callers still see the patched function.
}
