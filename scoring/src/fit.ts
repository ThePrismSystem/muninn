const STOCK = "stock";

export interface PairEdge {
  readonly a: string;
  readonly b: string;
  /** ln(score of a) − ln(score of b). */
  readonly logRatio: number;
  readonly weight: number;
}

function connectedToStock(edges: readonly PairEdge[]): Set<string> {
  const neighbors = new Map<string, string[]>();
  for (const { a, b } of edges) {
    neighbors.set(a, [...(neighbors.get(a) ?? []), b]);
    neighbors.set(b, [...(neighbors.get(b) ?? []), a]);
  }
  const reached = new Set<string>();
  const queue = neighbors.has(STOCK) ? [STOCK] : [];
  for (let driver = queue.shift(); driver !== undefined; driver = queue.shift()) {
    if (!reached.has(driver)) {
      reached.add(driver);
      queue.push(...(neighbors.get(driver) ?? []));
    }
  }
  return reached;
}

/**
 * Solves an augmented system (each row ends with its right-hand side) by Gaussian
 * elimination. The system here is a grounded weighted Laplacian, which is diagonally
 * dominant, so no row ever needs swapping.
 */
function solve(rows: number[][]): number[] {
  const size = rows.length;
  const cell = (row: number, column: number): number => rows[row]?.[column] ?? 0;
  for (let column = 0; column < size; column += 1) {
    const pivotRow = rows[column] ?? [];
    for (let row = column + 1; row < size; row += 1) {
      const factor = cell(row, column) / cell(column, column);
      rows[row] = (rows[row] ?? []).map((value, index) => value - factor * (pivotRow[index] ?? 0));
    }
  }
  const solution = new Array<number>(size).fill(0);
  for (let row = size - 1; row >= 0; row -= 1) {
    let rest = cell(row, size);
    for (let column = row + 1; column < size; column += 1) {
      rest -= cell(row, column) * (solution[column] ?? 0);
    }
    solution[row] = rest / cell(row, row);
  }
  return solution;
}

/**
 * Each driver's log score against stock, by weighted least squares over the pair
 * comparisons: minimizes Σ weight · (x[a] − x[b] − logRatio)² with stock fixed at 0.
 * This connects drivers never tested directly against stock. Only drivers linked to
 * stock through the comparisons get a score; the result is empty when none touch stock.
 */
export function fitAgainstStock(edges: readonly PairEdge[]): Map<string, number> {
  const reached = connectedToStock(edges);
  if (reached.size === 0) {
    return new Map();
  }
  const drivers = [...reached].filter((driver) => driver !== STOCK).sort();
  const position = new Map(drivers.map((driver, index) => [driver, index]));
  const size = drivers.length;
  const rows = drivers.map(() => new Array<number>(size + 1).fill(0));
  const add = (row: number, column: number, amount: number): void => {
    const target = rows[row];
    if (target !== undefined) {
      target[column] = (target[column] ?? 0) + amount;
    }
  };
  for (const { a, b, logRatio, weight } of edges) {
    const first = position.get(a);
    const second = position.get(b);
    if (first !== undefined) {
      add(first, first, weight);
      add(first, size, weight * logRatio);
    }
    if (second !== undefined) {
      add(second, second, weight);
      add(second, size, -weight * logRatio);
    }
    if (first !== undefined && second !== undefined) {
      add(first, second, -weight);
      add(second, first, -weight);
    }
  }
  const solution = solve(rows);
  return new Map([
    [STOCK, 0],
    ...drivers.map((driver, index): [string, number] => [driver, solution[index] ?? 0]),
  ]);
}
