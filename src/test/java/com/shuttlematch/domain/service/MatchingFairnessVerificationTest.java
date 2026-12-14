package com.shuttlematch.domain.service;

import static org.junit.jupiter.api.Assertions.fail;

import com.shuttlematch.domain.model.match.Match;
import com.shuttlematch.domain.model.match.MatchSchedule;
import com.shuttlematch.domain.model.match.Pair;
import com.shuttlematch.domain.model.room.ParticipantId;
import com.shuttlematch.domain.model.room.RoomId;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link MatchingDomainService} の約束を、小さな構成を全部列挙して本物のコードで確かめる有界網羅検証。
 * <p>
 * 範囲: 参加者 4〜{@value #MAX_PARTICIPANTS} 人 × コート 1〜{@value #MAX_COURTS} × セット数
 * {@link #SET_COUNTS} × 固定ペア 0〜2 組 × 操作(生成 / 開始後の再編成 / セット追加。
 * それぞれ在席の変化なし・早退1人・途中参加1人・両方)× 乱数シード {@value #SEEDS} 通り。
 * 構成と操作は網羅、乱数(タイブレーク・シャッフル)はシードで標本を取る。
 * <p>
 * 破れた約束は「形」(どの約束が、どんな状況で)に分類する。{@link #KNOWN_SHAPES} に無い形が
 * 1件でもあれば失敗し、その形ごとに構成の小さい順で最初の反例を試合表つきで出す。
 * 既知の形(現行コードに残っている不具合)は件数だけ報告する。
 * 使い方・結果の読み方は {@code .claude/skills/verify-matching-fairness/SKILL.md}。
 * 通常の {@code ./gradlew test} からは外してあり、{@code ./gradlew verifyMatching} で走る。
 */
@Tag("verification")
class MatchingFairnessVerificationTest {

    static final int MAX_PARTICIPANTS = 16;
    static final int MAX_COURTS = 3;
    static final List<Integer> SET_COUNTS = List.of(1, 2, 3, 5, 8);
    static final int SEEDS = Integer.getInteger("verify.seeds", 3);

    /** 混ぜモード(休み ≧ 出場)で許す連続休みの上限。本体の MAX_CONSECUTIVE_REST と同じ値。 */
    static final int MIXING_MAX_CONSECUTIVE_REST = 2;

    private static final RoomId ROOM = RoomId.of(new UUID(0, 0));
    private static final OffsetDateTime STARTED = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    /**
     * 現行コードで破れることが分かっている形。本体を直したら、ここから外す(件数 0 と報告される)。
     * 形の説明と見つけた経緯は .claude/skills/verify-matching-fairness/SKILL.md の「既知の不具合」。
     */
    static final Set<String> KNOWN_SHAPES = Set.of();

    record Violation(String shape, String message) {}

    enum Op { GENERATE, REPLAN_FIRST, REPLAN_LAST, ADD_SETS }

    enum Change { NONE, LEAVE, JOIN, LEAVE_AND_JOIN }

    record Scenario(int participants, int courts, int sets, int fixedPairs, Op op, Change change, long seed) {
        @Override
        public String toString() {
            String opText = switch (op) {
                case GENERATE -> "生成";
                case REPLAN_FIRST -> "1セット目まで開始→再編成";
                case REPLAN_LAST -> "最後の1つ手前まで開始→再編成";
                case ADD_SETS -> "全セット開始→2セット追加";
            };
            String changeText = switch (change) {
                case NONE -> "在席の変化なし";
                case LEAVE -> "最後の番号の人が早退";
                case JOIN -> "1人が途中参加";
                case LEAVE_AND_JOIN -> "早退1人+途中参加1人";
            };
            return participants + "人 " + courts + "コート " + sets + "セット 固定ペア" + fixedPairs
                    + "組 / " + opText + " / " + changeText + " / seed=" + seed;
        }
    }

    @Test
    void 約束が小さな構成のすべてで守られる() {
        // 既知の形を表示したいときは -Pverify.showKnown=true(既知の形の最初の反例も出す)。
        boolean showKnown = Boolean.getBoolean("verify.showKnown");
        int checked = 0;
        Map<String, Integer> tally = new TreeMap<>();
        Map<String, String> firstExample = new HashMap<>();
        for (Scenario s : scenarios()) {
            Violation v = check(s);
            checked++;
            if (v == null) continue;
            tally.merge(v.shape(), 1, Integer::sum);
            firstExample.putIfAbsent(v.shape(), s + "\n" + v.message());
        }
        StringBuilder sb = new StringBuilder("[verifyMatching] " + checked + " 構成を検査 (seeds=" + SEEDS + ")\n");
        for (String known : new java.util.TreeSet<>(KNOWN_SHAPES)) {
            sb.append("  既知: ").append(known).append(": ").append(tally.getOrDefault(known, 0)).append(" 件")
                    .append(tally.containsKey(known) ? "" : "  ← 0 件。直ったなら KNOWN_SHAPES と SKILL.md から外す")
                    .append('\n');
            if (showKnown && tally.containsKey(known)) {
                sb.append("    最初の反例: ").append(firstExample.get(known).replace("\n", "\n    ")).append('\n');
            }
        }
        List<String> unknown = tally.keySet().stream().filter(k -> !KNOWN_SHAPES.contains(k)).toList();
        System.out.println(sb);
        if (!unknown.isEmpty()) {
            StringBuilder f = new StringBuilder("既知でない形で約束が破れた:\n");
            for (String k : unknown) {
                f.append("--- ").append(k).append(": ").append(tally.get(k)).append(" 件。最初の反例(構成の小さい順):\n  ")
                        .append(firstExample.get(k)).append('\n');
            }
            fail(f.toString());
        }
    }

    static List<Scenario> scenarios() {
        List<Scenario> out = new ArrayList<>();
        for (int n = 4; n <= MAX_PARTICIPANTS; n++) {
            for (int c = 1; c <= Math.min(MAX_COURTS, n / 4); c++) {
                for (int sets : SET_COUNTS) {
                    for (int fp = 0; fp <= 2 && 2 * fp <= n - 1; fp++) {
                        for (Op op : Op.values()) {
                            for (Change ch : Change.values()) {
                                if (op == Op.GENERATE && ch != Change.NONE) continue;
                                if ((op == Op.REPLAN_FIRST || op == Op.REPLAN_LAST) && sets < 2) continue;
                                if (op == Op.REPLAN_LAST && sets == 2) continue; // REPLAN_FIRST と同じ
                                if (n + delta(ch) < 4) continue; // 1コートも組めない(例外が仕様)
                                for (long seed = 0; seed < SEEDS; seed++) {
                                    out.add(new Scenario(n, c, sets, fp, op, ch, seed));
                                }
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    private static int delta(Change ch) {
        return switch (ch) {
            case NONE, LEAVE_AND_JOIN -> 0;
            case LEAVE -> -1;
            case JOIN -> 1;
        };
    }

    // ------------------------------------------------------------------ 実行

    /** シナリオを本物の MatchingDomainService で実行し、最初に破れた約束を文章で返す(守られていれば null)。 */
    static Violation check(Scenario s) {
        try {
            return run(s);
        } catch (RuntimeException e) {
            // 約束0: 1コート以上組める在席なら、生成・再編成・セット追加は例外を投げない。
            return new Violation("約束0 / その他", "約束0(例外を投げない)が破れた: " + e);
        }
    }

    static Violation run(Scenario s) {
        MatchingDomainService service = new MatchingDomainService(new Random(s.seed()));
        List<ParticipantId> original = ids(1, s.participants());
        List<Pair> fixedPairs = new ArrayList<>();
        for (int i = 0; i < s.fixedPairs(); i++) {
            fixedPairs.add(new Pair(original.get(2 * i), original.get(2 * i + 1)));
        }
        Labels labels = new Labels(original);

        MatchSchedule generated = service.generate(ROOM, original, s.courts(), s.sets(), fixedPairs);
        if (s.op() == Op.GENERATE) {
            return classify(List.of(), Set.copyOf(original), original, verify(
                    s, labels, List.of(), Set.copyOf(original), original, fixedPairs,
                    generated, s.courts(), s.sets()));
        }

        List<ParticipantId> pool = new ArrayList<>(original);
        if (s.change() == Change.LEAVE || s.change() == Change.LEAVE_AND_JOIN) {
            pool.remove(pool.size() - 1); // 固定ペアは若い番号なので、早退者は固定ペアに入っていない
        }
        if (s.change() == Change.JOIN || s.change() == Change.LEAVE_AND_JOIN) {
            ParticipantId joiner = id(100);
            pool.add(joiner);
            labels.add(joiner, "新");
        }

        int startedSets = switch (s.op()) {
            case REPLAN_FIRST -> 1;
            case REPLAN_LAST -> s.sets() - 1;
            case ADD_SETS -> s.sets();
            case GENERATE -> throw new IllegalStateException();
        };
        List<Match> withStarted = generated.matches().stream()
                .map(m -> m.setNumber() <= startedSets ? m.withStartedAt(STARTED) : m)
                .toList();
        // 本番と同じく、開始したセットごとに「開始した時点の在席者」を記録しておく
        // (StartSetUseCase が room.activeParticipantIds() を残す)。開始済みの間は全員在席だった。
        Map<Integer, Set<ParticipantId>> attendance = new HashMap<>();
        for (int set = 1; set <= startedSets; set++) attendance.put(set, Set.copyOf(original));
        MatchSchedule existing = new MatchSchedule(ROOM, withStarted, attendance);
        List<Match> committed = withStarted.stream().filter(m -> m.setNumber() <= startedSets).toList();

        if (s.op() == Op.ADD_SETS) {
            int courts = Math.max(1, Math.min(s.courts(), pool.size() / 4));
            MatchSchedule result = service.addSets(existing, pool, s.courts(), 2, fixedPairs);
            return classify(committed, Set.copyOf(original), pool, verify(
                    s, labels, committed, Set.copyOf(original), pool, fixedPairs,
                    result, courts, s.sets() + 2));
        }
        int courts = Math.min(s.courts(), pool.size() / 4);
        MatchSchedule result = service.replanFuture(existing, pool, s.courts(), fixedPairs);
        return classify(committed, Set.copyOf(original), pool, verify(
                s, labels, committed, Set.copyOf(original), pool, fixedPairs,
                result, courts, s.sets()));
    }

    /** 破れた約束を形に分ける。形は「約束N / 状況」で、状況は既知の不具合の見分けに使う。 */
    static Violation classify(
            List<Match> committed, Set<ParticipantId> oldPool, List<ParticipantId> pool, String message) {
        if (message == null) return null;
        String promise = message.substring(0, message.indexOf('('));
        boolean zeroRester = !committed.isEmpty() && pool.stream().anyMatch(
                p -> oldPool.contains(p) && committed.stream().noneMatch(m -> m.hasParticipant(p)));
        String situation;
        if (message.contains("混ぜモード")) {
            situation = "混ぜモード";
        } else if (zeroRester) {
            situation = "開始済みセットを全部休んだ在席者がいる";
        } else {
            situation = "その他";
        }
        return new Violation(promise + " / " + situation, message);
    }

    // ------------------------------------------------------------------ 約束

    /**
     * 結果が約束を守っているか。committed は手を付けてはいけない開始済みの試合、
     * oldPool は committed を組んだときの在席、pool は今の在席。
     */
    static String verify(
            Scenario s, Labels labels, List<Match> committed, Set<ParticipantId> oldPool,
            List<ParticipantId> pool, List<Pair> fixedPairs, MatchSchedule result,
            int expectedCourts, int expectedSetCount) {
        List<Match> all = result.matches();
        String table = "\n" + render(labels, all, pool, oldPool, committed);

        // 約束1: 開始済みの試合は1件も変わらない。
        if (all.size() < committed.size() || !all.subList(0, committed.size()).equals(committed)) {
            return "約束1(開始済みセットは不変)が破れた: 開始済みの試合が書き換わった" + table;
        }
        List<Match> fresh = all.subList(committed.size(), all.size());
        int firstNew = committed.stream().mapToInt(Match::setNumber).max().orElse(0) + 1;

        // 約束2: セット数・コート割り・試合番号の形が正しい。
        if (result.setCount() != expectedSetCount) {
            return "約束2(形)が破れた: セット数が " + result.setCount() + "(期待 " + expectedSetCount + ")" + table;
        }
        Set<Integer> matchNumbers = new HashSet<>();
        for (Match m : all) {
            if (!matchNumbers.add(m.matchNumber().value())) {
                return "約束2(形)が破れた: 試合番号 " + m.matchNumber().value() + " が重複" + table;
            }
        }
        Set<ParticipantId> poolSet = new HashSet<>(pool);
        Map<Integer, List<Match>> bySet = new TreeMap<>();
        for (Match m : fresh) bySet.computeIfAbsent(m.setNumber(), k -> new ArrayList<>()).add(m);
        for (int set = firstNew; set <= expectedSetCount; set++) {
            List<Match> ms = bySet.getOrDefault(set, List.of());
            if (ms.size() != expectedCourts) {
                return "約束2(形)が破れた: 第" + set + "セットの試合数が " + ms.size()
                        + "(期待 " + expectedCourts + " コート)" + table;
            }
            Set<Integer> courts = new HashSet<>();
            Set<ParticipantId> seen = new HashSet<>();
            for (Match m : ms) {
                courts.add(m.courtNumber());
                for (ParticipantId p : players(m)) {
                    if (!poolSet.contains(p)) {
                        return "約束2(形)が破れた: 第" + set + "セットに在席していない " + labels.of(p) + " が出ている" + table;
                    }
                    if (!seen.add(p)) {
                        return "約束2(形)が破れた: 第" + set + "セットで " + labels.of(p) + " が2試合に出ている" + table;
                    }
                }
            }
            for (int c = 1; c <= expectedCourts; c++) {
                if (!courts.contains(c)) {
                    return "約束2(形)が破れた: 第" + set + "セットにコート" + c + "が無い" + table;
                }
            }
        }

        // 約束3: 固定ペアは常に一緒に出入りし、同じ Pair に入る。
        List<Pair> activePairs = fixedPairs.stream()
                .filter(fp -> poolSet.contains(fp.player1()) && poolSet.contains(fp.player2()))
                .toList();
        for (int set = firstNew; set <= expectedSetCount; set++) {
            for (Pair fp : activePairs) {
                boolean together = false;
                boolean any = false;
                for (Match m : bySet.get(set)) {
                    if (m.hasParticipant(fp.player1()) || m.hasParticipant(fp.player2())) any = true;
                    if (m.pairA().equals(fp) || m.pairB().equals(fp)) together = true;
                }
                if (any && !together) {
                    return "約束3(固定ペア)が破れた: 第" + set + "セットで固定ペア "
                            + labels.of(fp.player1()) + "・" + labels.of(fp.player2()) + " が別々になった" + table;
                }
            }
        }

        // 約束4: 出場回数の差は最大1(開始時点で差が既に開いていれば、それより広がらない)。
        // 固定ペアがあると構成によっては差1を守れない(5人1コート+固定ペアはペアが毎回出るしかない)
        // ので、この約束は固定ペアが在席していない構成だけで確かめる。
        if (activePairs.isEmpty()) {
            Map<ParticipantId, Integer> count = baselineCounts(pool, oldPool, committed);
            int initialSpread = spread(count);
            int allowed = Math.max(1, initialSpread);
            for (int set = firstNew; set <= expectedSetCount; set++) {
                for (Match m : bySet.get(set)) for (ParticipantId p : players(m)) count.merge(p, 1, Integer::sum);
                if (spread(count) > allowed) {
                    return "約束4(出場回数の差は最大1)が破れた: 第" + set + "セット終了時点で差が "
                            + spread(count) + "(許容 " + allowed + ")。回数 " + labels.counts(count) + table;
                }
            }
        }

        // 約束5: 連続休み。休み < 出場 の構成では同じ人が2セット続けて休まない。
        // 休み ≧ 出場(混ぜモード)では連続休みは MIXING_MAX_CONSECUTIVE_REST セットまで。
        // 開始済みセットとの境目もまたいで数える(途中参加者は参加前を休みと数えない)。
        // 約束4と同じく固定ペアが在席する構成は外す(5人1コート+固定ペア2組だと5番は出る余地が無い)。
        // 混ぜモードの上限は 人数 ≦ 2.5×出場人数(8〜10人1コート・16〜20人2コート)のときだけ確かめる。
        // 本体はそこでだけ上限を厳密に守る(それより多いと守るほど顔ぶれが固まるので、ペナルティだけにしている。
        // 3倍を超えると平均の休み間隔が2セットを超え、そもそも公平性と両立できない)。
        int required = 4 * expectedCourts;
        boolean mixing = pool.size() >= 2 * required;
        if (activePairs.isEmpty() && pool.size() > required && !(mixing && 2 * pool.size() > 5 * required)) {
            int maxRest = mixing ? MIXING_MAX_CONSECUTIVE_REST : 1;
            Map<ParticipantId, Integer> restStreak = new HashMap<>();
            for (ParticipantId p : pool) {
                restStreak.put(p, oldPool.contains(p) ? trailingRests(p, committed, firstNew - 1) : 0);
            }
            for (int set = firstNew; set <= expectedSetCount; set++) {
                Set<ParticipantId> playing = new HashSet<>();
                for (Match m : bySet.get(set)) playing.addAll(players(m));
                for (ParticipantId p : pool) {
                    int r = playing.contains(p) ? 0 : restStreak.get(p) + 1;
                    restStreak.put(p, r);
                    if (r > maxRest) {
                        return "約束5(連続休み)が破れた: " + labels.of(p) + " が第" + set + "セットまで " + r
                                + " セット続けて休み(上限 " + maxRest + (mixing ? "、混ぜモード" : "") + ")" + table;
                    }
                }
            }
        }
        return null;
    }

    /**
     * 開始済みの出場回数。途中参加者(開始済みセットのときに在席していなかった人)だけを
     * 「在席していた人の最大回数」で揃える(本体の seededPlayCounts の意図。遅刻分は埋め合わせない)。
     * 在席していて開始済みセットを全部休んだ人は 0 回のまま数える。
     */
    static Map<ParticipantId, Integer> baselineCounts(
            List<ParticipantId> pool, Set<ParticipantId> oldPool, List<Match> committed) {
        Map<ParticipantId, Integer> appeared = new HashMap<>();
        for (Match m : committed) for (ParticipantId p : players(m)) appeared.merge(p, 1, Integer::sum);
        int seed = pool.stream().filter(oldPool::contains)
                .mapToInt(p -> appeared.getOrDefault(p, 0)).max().orElse(0);
        Map<ParticipantId, Integer> count = new HashMap<>();
        for (ParticipantId p : pool) count.put(p, oldPool.contains(p) ? appeared.getOrDefault(p, 0) : seed);
        return count;
    }

    static int trailingRests(ParticipantId p, List<Match> committed, int lastSet) {
        int r = 0;
        for (int set = lastSet; set >= 1; set--) {
            final int s = set;
            boolean played = committed.stream().anyMatch(m -> m.setNumber() == s && m.hasParticipant(p));
            if (played) break;
            r++;
        }
        return r;
    }

    static int spread(Map<ParticipantId, Integer> count) {
        int max = count.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        int min = count.values().stream().mapToInt(Integer::intValue).min().orElse(0);
        return max - min;
    }

    static List<ParticipantId> players(Match m) {
        return List.of(m.pairA().player1(), m.pairA().player2(), m.pairB().player1(), m.pairB().player2());
    }

    // ------------------------------------------------------------------ 反例の表示

    static ParticipantId id(int n) {
        return ParticipantId.of(new UUID(0, n));
    }

    static List<ParticipantId> ids(int from, int count) {
        List<ParticipantId> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(id(from + i));
        return out;
    }

    /** 参加者をアプリの番号(1, 2, …。途中参加は「新」)で表示する。 */
    static final class Labels {
        private final Map<ParticipantId, String> names = new HashMap<>();

        Labels(List<ParticipantId> original) {
            for (int i = 0; i < original.size(); i++) names.put(original.get(i), String.valueOf(i + 1));
        }

        void add(ParticipantId p, String name) {
            names.put(p, name);
        }

        String of(ParticipantId p) {
            return names.getOrDefault(p, "?");
        }

        String counts(Map<ParticipantId, Integer> count) {
            StringBuilder sb = new StringBuilder();
            count.entrySet().stream()
                    .sorted(java.util.Comparator.comparing(e -> e.getKey().value()))
                    .forEach(e -> sb.append(of(e.getKey())).append('=').append(e.getValue()).append(' '));
            return sb.toString().trim();
        }
    }

    static String render(
            Labels labels, List<Match> all, List<ParticipantId> pool, Set<ParticipantId> oldPool,
            List<Match> committed) {
        Map<Integer, List<Match>> bySet = new TreeMap<>();
        for (Match m : all) bySet.computeIfAbsent(m.setNumber(), k -> new ArrayList<>()).add(m);
        Set<Integer> startedSets = new HashSet<>();
        for (Match m : committed) startedSets.add(m.setNumber());
        StringBuilder sb = new StringBuilder("  試合表(* は開始済み):\n");
        Set<ParticipantId> poolSet = new LinkedHashSet<>(pool);
        bySet.forEach((set, ms) -> {
            sb.append("    第").append(set).append("セット").append(startedSets.contains(set) ? "*" : " ").append(": ");
            Set<ParticipantId> playing = new HashSet<>();
            for (Match m : ms) {
                sb.append("[コート").append(m.courtNumber()).append(' ')
                        .append(labels.of(m.pairA().player1())).append('・').append(labels.of(m.pairA().player2()))
                        .append(" vs ")
                        .append(labels.of(m.pairB().player1())).append('・').append(labels.of(m.pairB().player2()))
                        .append("] ");
                playing.addAll(players(m));
            }
            List<String> rest = new ArrayList<>();
            boolean started = startedSets.contains(set);
            for (ParticipantId p : poolSet) {
                // 開始済みセットには、そのとき在席していなかった途中参加者を休みとして出さない
                if (!playing.contains(p) && (!started || oldPool.contains(p))) rest.add(labels.of(p));
            }
            sb.append("休み: ").append(rest.isEmpty() ? "なし" : String.join(",", rest)).append('\n');
        });
        return sb.toString();
    }
}
