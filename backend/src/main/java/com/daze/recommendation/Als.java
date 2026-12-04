package com.daze.recommendation;

import com.daze.recommendation.Interactions.Triple;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Implicit-feedback ALS (Hu, Koren and Volinsky 2008). Every interaction says "likes this" with confidence
 * {@code 1 + alpha·weight}; everything unseen says "doesn't" with confidence 1. Alternates exact least-squares solves
 * for actors and products, each a k×k system solved by Cholesky, using the YᵀY trick so the cost follows the
 * interactions, not actors × products.
 */
final class Als {

    record Params(int factors, double lambda, double alpha, int iterations, long seed) {
        static final Params DEFAULTS = new Params(16, 0.1, 10, 10, 42);
    }

    /** Trained factors: one vector per actor and per product, same length. */
    record Model(List<String> userIds, double[][] userFactors, List<UUID> itemIds, double[][] itemFactors) {

        private Map<Object, Integer> index(List<?> ids) {
            Map<Object, Integer> m = new HashMap<>();
            for (int i = 0; i < ids.size(); i++) {
                m.put(ids.get(i), i);
            }
            return m;
        }

        double[] userVector(String actor) {
            Integer i = index(userIds).get(actor);
            return i == null ? null : userFactors[i];
        }

        double[] itemVector(UUID item) {
            Integer i = index(itemIds).get(item);
            return i == null ? null : itemFactors[i];
        }

        Map<UUID, double[]> items() {
            Map<UUID, double[]> m = new LinkedHashMap<>();
            for (int i = 0; i < itemIds.size(); i++) {
                m.put(itemIds.get(i), itemFactors[i]);
            }
            return m;
        }

        /**
         * Product vectors for comparing products with each other: {@code e_i = Lᵀ·y_i} where {@code XᵀX = L·Lᵀ}, so
         * {@code e_i · e_j} is the dot product of the two products' predicted scores across every shopper. Raw factors
         * aren't comparable when there are fewer products than factors (each can take its own axis); these are.
         */
        Map<UUID, double[]> itemEmbeddings() {
            int k = itemFactors.length == 0 ? 0 : itemFactors[0].length;
            double[][] gram = new double[k][k];
            for (double[] x : userFactors) {
                for (int a = 0; a < k; a++) {
                    for (int b = 0; b < k; b++) {
                        gram[a][b] += x[a] * x[b];
                    }
                }
            }
            for (int a = 0; a < k; a++) {
                gram[a][a] += 1e-9;
            }
            double[][] l = cholesky(gram);
            Map<UUID, double[]> m = new LinkedHashMap<>();
            for (int i = 0; i < itemIds.size(); i++) {
                double[] y = itemFactors[i], e = new double[k];
                for (int c = 0; c < k; c++) {
                    double s = 0;
                    for (int r = c; r < k; r++) {
                        s += l[r][c] * y[r]; // (Lᵀ·y)_c = Σ_r L[r][c]·y[r], L lower-triangular
                    }
                    e[c] = s;
                }
                m.put(itemIds.get(i), e);
            }
            return m;
        }

        Map<String, double[]> users() {
            Map<String, double[]> m = new LinkedHashMap<>();
            for (int i = 0; i < userIds.size(); i++) {
                m.put(userIds.get(i), userFactors[i]);
            }
            return m;
        }
    }

    private record Entry(int other, double confidence) {}

    private Als() {}

    static Model train(List<Triple> triples, Params p) {
        Map<String, Integer> users = new LinkedHashMap<>();
        Map<UUID, Integer> items = new LinkedHashMap<>();
        for (Triple t : triples) {
            users.putIfAbsent(t.actor(), users.size());
            items.putIfAbsent(t.productId(), items.size());
        }
        List<List<Entry>> byUser = lists(users.size()), byItem = lists(items.size());
        for (Triple t : triples) {
            int u = users.get(t.actor()), i = items.get(t.productId());
            double c = 1 + p.alpha() * t.weight();
            byUser.get(u).add(new Entry(i, c));
            byItem.get(i).add(new Entry(u, c));
        }
        Random rnd = new Random(p.seed());
        double[][] x = init(users.size(), p.factors(), rnd), y = init(items.size(), p.factors(), rnd);
        for (int it = 0; it < p.iterations(); it++) {
            solveAll(x, y, byUser, p);
            solveAll(y, x, byItem, p);
        }
        return new Model(new ArrayList<>(users.keySet()), x, new ArrayList<>(items.keySet()), y);
    }

    /** Re-solves every row of {@code target} holding {@code fixed} constant. */
    private static void solveAll(double[][] target, double[][] fixed, List<List<Entry>> rows, Params p) {
        int k = p.factors();
        double[][] gram = new double[k][k]; // YᵀY
        for (double[] f : fixed) {
            for (int a = 0; a < k; a++) {
                for (int b = 0; b < k; b++) {
                    gram[a][b] += f[a] * f[b];
                }
            }
        }
        for (int r = 0; r < target.length; r++) {
            double[][] m = new double[k][k];
            double[] rhs = new double[k];
            for (int a = 0; a < k; a++) {
                System.arraycopy(gram[a], 0, m[a], 0, k);
                m[a][a] += p.lambda();
            }
            for (Entry e : rows.get(r)) {
                double[] f = fixed[e.other()];
                for (int a = 0; a < k; a++) {
                    rhs[a] += e.confidence() * f[a]; // preference 1
                    double fa = (e.confidence() - 1) * f[a];
                    for (int b = 0; b < k; b++) {
                        m[a][b] += fa * f[b];
                    }
                }
            }
            target[r] = solve(m, rhs);
        }
    }

    /** Lower-triangular L with A = L·Lᵀ, for symmetric positive-definite A. */
    static double[][] cholesky(double[][] a) {
        int n = a.length;
        double[][] l = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j <= i; j++) {
                double s = a[i][j];
                for (int q = 0; q < j; q++) {
                    s -= l[i][q] * l[j][q];
                }
                if (i == j) {
                    l[i][i] = Math.sqrt(Math.max(s, 1e-12));
                } else {
                    l[i][j] = s / l[j][j];
                }
            }
        }
        return l;
    }

    /** Solves {@code A·x = b} for symmetric positive-definite A by Cholesky (A = L·Lᵀ). */
    static double[] solve(double[][] a, double[] b) {
        int n = b.length;
        double[][] l = cholesky(a);
        double[] z = new double[n];
        for (int i = 0; i < n; i++) {
            double s = b[i];
            for (int q = 0; q < i; q++) {
                s -= l[i][q] * z[q];
            }
            z[i] = s / l[i][i];
        }
        double[] x = new double[n];
        for (int i = n - 1; i >= 0; i--) {
            double s = z[i];
            for (int q = i + 1; q < n; q++) {
                s -= l[q][i] * x[q];
            }
            x[i] = s / l[i][i];
        }
        return x;
    }

    private static double[][] init(int rows, int k, Random rnd) {
        double[][] m = new double[rows][k];
        for (double[] row : m) {
            for (int a = 0; a < k; a++) {
                row[a] = rnd.nextGaussian() * 0.1;
            }
        }
        return m;
    }

    private static <T> List<List<T>> lists(int n) {
        List<List<T>> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new ArrayList<>());
        }
        return out;
    }
}
