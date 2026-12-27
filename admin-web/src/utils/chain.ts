import type { CustodyChainBlock, CustodyChainVerification } from '../types/custody'

export function buildChainView(result: CustodyChainVerification | null, listedBlocks: readonly CustodyChainBlock[]) {
  const brokenSeqNo = result && !result.valid ? result.brokenSeqNo : null
  const state = !result ? 'unchecked' : !result.valid ? 'tampered' : result.totalBlocks === 0 ? 'empty' : 'verified'
  return {
    state,
    brokenSeqNo,
    reason: result?.reason ?? null,
    totalBlocks: result?.totalBlocks ?? listedBlocks.length,
    blocks: [...(result?.blocks ?? listedBlocks)].sort((aBlock, bBlock) => aBlock.seqNo - bBlock.seqNo)
      .map((block) => ({ ...block, tampered: brokenSeqNo !== null && block.seqNo === brokenSeqNo })),
  }
}
