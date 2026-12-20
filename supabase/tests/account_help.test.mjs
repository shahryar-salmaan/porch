import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { stripTypeScriptTypes } from 'node:module'
import { runInNewContext } from 'node:vm'

const source = readFileSync(new URL('../functions/account-help/index.ts', import.meta.url), 'utf8')
const handler = stripTypeScriptTypes(source.replace(/^import .*$/m, ''))

for (const [scenario, status] of Object.entries({
  anonymous: 401, malformed: 400, forbidden: 403, cooldown: 429,
  unconfirmed: 400, mismatch: 502, failure: 502, success: 200
})) test(scenario, async () => {
  let serve, issued = false
  const email = 'test@example.invalid'
  const admin = {
    getUserById: async id => ({data:{user:{id,email,email_confirmed_at:scenario !== 'unconfirmed'}}}),
    generateLink: async args => {
      issued = true
      assert.deepEqual({...args}, {type:'recovery',email})
      if (scenario === 'failure') throw Error(email)
      return {data:{properties:{email_otp:'123456'},user:{id:scenario === 'mismatch' ? 'other' : 'target'}}}
    }
  }
  runInNewContext(handler, {
    Deno:{env:{get:k=>k},serve:fn=>{serve=fn}}, Response,
    createClient: (_,key,opts) => key === 'SUPABASE_SERVICE_ROLE_KEY' ? {auth:{admin}} : {
      rpc: async (name,args) => {
        assert.equal(opts.global.headers.Authorization,'Bearer test')
        assert.equal(name,'staff_password_reset_target')
        assert.equal(args.p_profile,'profile')
        if (scenario === 'forbidden') return {error:{message:'denied'}}
        if (scenario === 'cooldown') return {error:{message:'too_frequent'}}
        return {data:'target'}
      }
    }
  })
  const response = await serve(new Request('https://example.invalid', {
    method:'POST', headers:scenario === 'anonymous' ? {} : {Authorization:'Bearer test'},
    body:scenario === 'malformed' ? '{' : JSON.stringify({profile_id:'profile',reason:'Verified independently'})
  }))
  assert.equal(response.status,status)
  assert.equal(response.headers.get('cache-control'),'no-store')
  assert.equal(issued,status === 200 || status === 502)
  const result = await response.json()
  if (status === 200) assert.deepEqual(result,{code:'123456'})
  else assert.doesNotMatch(JSON.stringify(result),/123456|test@example|target/)
})

