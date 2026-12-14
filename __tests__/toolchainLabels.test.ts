import {formatSessionAge, sessionTitle, toolchainInstallLabel} from '../src/terminal/toolchainLabels';
import {TERMINAL_TOOLCHAIN_TARGETS} from '../src/native/NativeTerminalRuntime';

describe('toolchain labels', () => {
  test('names Orca Server in install screens and the session lists', () => {
    expect(TERMINAL_TOOLCHAIN_TARGETS).toContain('orca');
    expect(toolchainInstallLabel('orca')).toBe('Orca Server');
    expect(sessionTitle({sessionId: 's-1-1', toolchain: 'orca', startedAtMs: 0})).toBe('Orca Server');
    expect(sessionTitle({sessionId: 's-1-2', toolchain: 'shell', startedAtMs: 0})).toBe('Bare terminal');
  });
});

describe('formatSessionAge', () => {
  const now = 1_700_000_000_000;
  const minute = 60_000;

  beforeEach(() => jest.spyOn(Date, 'now').mockReturnValue(now));
  afterEach(() => jest.restoreAllMocks());

  test.each([
    [0, 'just started'],
    [minute - 1, 'just started'],
    [minute, '1 min'],
    [2 * minute - 1, '1 min'],
    [59 * minute, '59 min'],
    [60 * minute, '1 hr'],
    [61 * minute, '1 hr 1 min'],
    [(3 * 60 + 25) * minute, '3 hr 25 min'],
  ])('formats an age of %d ms as %s', (ageMs, expected) => {
    expect(formatSessionAge(now - ageMs)).toBe(expected);
  });

  test('treats a start time in the future as just started', () => {
    expect(formatSessionAge(now + 5 * minute)).toBe('just started');
  });
});
