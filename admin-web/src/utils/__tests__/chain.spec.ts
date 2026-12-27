import { describe, expect, it } from 'vitest'
import type { CustodyChainBlock, CustodyChainVerification } from '../../types/custody'
import { buildChainView } from '../chain'

function block(seqNo: number): CustodyChainBlock {
  return {
    id: seqNo, orderId: 27, itemId: 4, seqNo, action: 'CREATED', actorUserId: 7,
    photoSha256: 'c'.repeat(64), payloadSummary: null, prevHash: 'a'.repeat(64),
    currentHash: 'b'.repeat(64), recordedAtMs: 1, createdAt: '2026-12-27T11:00:00',
  }
}

function verdict(changes: Partial<CustodyChainVerification> = {}): CustodyChainVerification {
  return { orderId: 27, valid: true, totalBlocks: 2, brokenSeqNo: null, reason: null, blocks: [block(2), block(1)], ...changes }
}

describe('SHA-256 chain verification presentation', () => {
  it('sorts the verified snapshot without rewriting recorded hashes', () => {
    const result = verdict()
    const view = buildChainView(result, [block(1)])
    expect(view.state).toBe('verified')
    expect(view.blocks.map(({ seqNo, tampered }) => [seqNo, tampered])).toEqual([[1, false], [2, false]])
    expect(view.blocks[0].photoSha256).toBe('c'.repeat(64))
    expect(result.blocks[0].seqNo).toBe(2)
  })

  it('marks the reported broken sequence and preserves the backend reason', () => {
    const view = buildChainView(verdict({ valid: false, brokenSeqNo: 2, reason: '区块哈希不一致' }), [])
    expect(view).toMatchObject({ state: 'tampered', brokenSeqNo: 2, reason: '区块哈希不一致' })
    expect(view.blocks.map(({ tampered }) => tampered)).toEqual([false, true])
  })

  it('does not label an empty chain verified or stale list blocks checked', () => {
    const view = buildChainView(verdict({ totalBlocks: 0, blocks: [] }), [block(4)])
    expect(view).toMatchObject({ state: 'empty', blocks: [] })
    const pending = buildChainView(null, [block(4)])
    expect(pending).toMatchObject({ state: 'unchecked', blocks: [{ seqNo: 4, tampered: false }] })
  })
})
