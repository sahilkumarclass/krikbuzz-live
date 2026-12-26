// Keep the client hints in sync with SignupRequest. The API enforces the policy independently.
export function passwordProblem(password, email) {
  if ([...password].length < 15) return 'Use at least 15 characters for your password.'
  if (new TextEncoder().encode(password).length > 72) return 'Password exceeds the 72-byte limit. Try a shorter passphrase.'
  const value = password.toLowerCase().trim()
  const compact = value.replace(/[^a-z0-9]/g, '')
  if (email && value.includes(email.toLowerCase())) return 'Choose a password that does not contain your email.'
  if (new Set(value).size < 4 || /^(.{1,8})\1+$/u.test(value) || 'abcdefghijklmnopqrstuvwxyz'.includes(value) ||
      /^(password|qwerty|letmein|iloveyou|welcome|admin|krikbuzz|passw0rd)[0-9]*$/.test(compact) ||
      /^(1234567890?|0123456789|9876543210?)[0-9]*$/.test(compact)) {
    return 'Choose a less predictable password without repeated patterns.'
  }
  return ''
}
