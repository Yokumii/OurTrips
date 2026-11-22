import { describe, expect, it } from 'vitest'
import { aggregateSpending, formatCurrency, normalizeCurrency } from '../src/shared/geo.ts'
import type { BillDTO, CostInfo, MomentDTO } from '../src/shared/types.ts'

const moment = (cost: CostInfo | null): MomentDTO => ({
  id: 'moment', spaceId: 'space', tripId: null, placeId: null,
  authorId: 'user', authorName: 'User', authorAvatarColor: '#000000',
  kind: 'moment', occurredAt: '2026-05-01T10:00:35+09:00', dateKey: '2026-05-01',
  text: '', cost, media: [], createdAt: '', updatedAt: '',
})

const bill = (amount: number, currency: string, kind: BillDTO['kind'] = 'expense'): BillDTO => ({
  id: 'bill', spaceId: 'space', tripId: null, momentId: null,
  authorId: 'user', authorName: 'User', authorAvatarColor: '#000000',
  occurredAt: '2026-05-01T10:00:00+08:00', dateKey: '2026-05-01',
  amount, currency, kind, category: '其他', note: '',
})

describe('multi-currency spending', () => {
  it.each(['', ' CNY ', 'rmb', '¥', '￥', undefined])('normalizes the CNY alias %s', (currency) => {
    expect(normalizeCurrency(currency)).toBe('CNY')
  })

  it('keeps currencies separate, combines aliases, and subtracts refunds', () => {
    const moments = [moment({ kind: 'food', items: [], amount: 100, currency: 'usd' }), moment(null)]
    const bills = [bill(20, ' RMB '), bill(5, 'CNY', 'refund'), bill(1000, 'JPY'), bill(25, 'USD')]
    expect(aggregateSpending(moments, bills)).toEqual([
      ['CNY', 15], ['JPY', 1000], ['USD', 125],
    ])
    expect(bills[0]!.currency).toBe(' RMB ')
    expect(moments[0]!.cost!.currency).toBe('usd')
  })

  it('does not select a fully refunded CNY balance ahead of positive foreign spending', () => {
    expect(aggregateSpending([], [bill(20, 'CNY'), bill(20, 'RMB', 'refund'), bill(5, 'USD')]))
      .toEqual([['USD', 5], ['CNY', 0]])
  })

  it('preserves net refunds without mixing currencies or clamping totals', () => {
    expect(aggregateSpending([], [bill(20, 'CNY', 'refund'), bill(10, 'USD', 'refund')]))
      .toEqual([['USD', -10], ['CNY', -20]])
    expect(aggregateSpending([], [])).toEqual([])
  })

  it('formats normalized currency codes consistently', () => {
    expect(formatCurrency(15, ' rmb ')).toBe('¥15')
    expect(formatCurrency(100, 'usd')).toBe('$100')
    expect(formatCurrency(10, 'cad')).toBe('CAD 10')
  })
})
