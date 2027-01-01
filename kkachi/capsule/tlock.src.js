// tlock.js is built from this file: npm i tlock-js@0.9.0 esbuild && npx esbuild tlock.src.js --bundle --minify --format=esm --platform=browser --outfile=tlock.js
import {timelockEncrypt,timelockDecrypt,HttpChainClient,HttpCachingChain,roundAt,roundTime,Buffer} from 'tlock-js'
const hash='52db9ba70e0cc0f6eaf7803dd07447a1f5477735fd3f661792ba94600c84e971'
// quicknet's public parameters, so sealing needs no network
const info={public_key:'83cf0f2896adee7eb8b5f01fcad3912212c437e0073e911fb90022d3e760183c8c4b450b6a0a6c3ac6a5776a2d1064510d1fec758c921cc22b0e17e63aaf4bcb5ed66304de9cf809bd274ca73bab4af5a6e9c76a4bc09e76eae8991ef5ece45a',period:3,genesis_time:1692803367,hash,groupHash:'f477d5c89f21a17c863a7f937c6a6d15859414d2be09cd448d4279af331c5d3e',schemeID:'bls-unchained-g1-rfc9380',metadata:{beaconID:'quicknet'}}
const opts={disableBeaconVerification:false,noCache:false,chainVerificationParams:{chainHash:hash,publicKey:info.public_key}}
export const roundFor=ms=>{let r=roundAt(ms,info);while(roundTime(info,r)<ms)r++;return r}
export const timeOf=r=>roundTime(info,r)
export const seal=(text,round)=>timelockEncrypt(round,Buffer.from(text,'utf8'),{options:opts,chain:()=>({info:async()=>info})})
export const open=async box=>(await timelockDecrypt(box,new HttpChainClient(new HttpCachingChain('https://api.drand.sh/'+hash,opts),opts,{}))).toString('utf8')
