import { describe, expect, it } from 'vitest'
import { passwordProblem } from './password'

describe('new password validation', () => {
  it('accepts a long passphrase and counts Unicode code points', () => {
    expect(passwordProblem('A warm day at the oval')).toBe('')
    expect(passwordProblem('ovalfan')).toContain('8')
    expect(passwordProblem('ovalfan🏏')).toBe('')
    expect(passwordProblem('some8!xy')).toBe('')
  })
  it('guards the bcrypt byte limit', () => {
    expect(passwordProblem('passphrase with ' + '🏏'.repeat(14))).toBe('')
    expect(passwordProblem('passphrase with ' + '🏏'.repeat(15))).toContain('72')
  })
  it('rejects predictable passwords and an embedded email', () => {
    for (const value of ['Password12345678!', '123456789012345', 'abcdeabcdeabcde', 'QuickUSER@test.com']) {
      expect(passwordProblem(value, 'user@test.com')).toBeTruthy()
    }
  })
})
