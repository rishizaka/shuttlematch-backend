package com.shuttlematch.domain.model.match;

import com.shuttlematch.domain.model.room.ParticipantId;
import com.shuttlematch.domain.model.room.RoomId;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 試合スケジュール(集約ルート)。1セッションの全試合を保持する。
 * <p>
 * {@code attendance} は開始済みセットごとの「開始した時点で在席していた参加者」。
 * 再編成・セット追加で、開始済みセットを全部休んだ在席者(出場0回のまま数える)と
 * 途中参加者(在席していなかったセットの分を補って数える)を見分けるのに使う。
 * 記録の無いセット(この仕組みより前に開始したもの)は在席が分からないものとして扱う。
 */
public record MatchSchedule(RoomId roomId, List<Match> matches, Map<Integer, Set<ParticipantId>> attendance) {

    public MatchSchedule {
        Objects.requireNonNull(roomId, "roomId は null にできません");
        Objects.requireNonNull(matches, "matches は null にできません");
        Objects.requireNonNull(attendance, "attendance は null にできません");
        matches = List.copyOf(matches); // 防御的コピー + 不変化
        Map<Integer, Set<ParticipantId>> copy = new TreeMap<>();
        attendance.forEach((set, present) -> copy.put(set, Set.copyOf(present)));
        attendance = Collections.unmodifiableMap(copy);
    }

    /** 在席の記録なしで作る(生成直後・開始前のスケジュール)。 */
    public MatchSchedule(RoomId roomId, List<Match> matches) {
        this(roomId, matches, Map.of());
    }

    /** 指定セットを開始した時点の在席者を記録した新しいスケジュールを返す。 */
    public MatchSchedule withAttendance(int setNumber, Set<ParticipantId> present) {
        Map<Integer, Set<ParticipantId>> next = new TreeMap<>(attendance);
        next.put(setNumber, present);
        return new MatchSchedule(roomId, matches, next);
    }

    /** 指定セットの在席の記録を消した新しいスケジュールを返す(開始の取り消し)。 */
    public MatchSchedule withoutAttendance(int setNumber) {
        Map<Integer, Set<ParticipantId>> next = new TreeMap<>(attendance);
        next.remove(setNumber);
        return new MatchSchedule(roomId, matches, next);
    }

    public int size() {
        return matches.size();
    }

    /** 指定参加者が出場する試合のみを抽出する。 */
    public List<Match> matchesOf(ParticipantId participant) {
        return matches.stream()
                .filter(match -> match.hasParticipant(participant))
                .toList();
    }

    /**
     * 次に開始できるセット番号(開始済みの最大セット + 1)。
     * セットは 1 から順番にのみ開始できるため、このセット以外は開始できない。
     */
    public int nextStartableSetNumber() {
        int maxStarted = matches.stream()
                .filter(Match::isStarted)
                .mapToInt(Match::setNumber)
                .max()
                .orElse(0);
        return maxStarted + 1;
    }

    /** このスケジュールのセット数。 */
    public int setCount() {
        return matches.stream().mapToInt(Match::setNumber).max().orElse(0);
    }
}
