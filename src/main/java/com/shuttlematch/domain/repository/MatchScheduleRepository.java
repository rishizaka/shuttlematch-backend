package com.shuttlematch.domain.repository;

import com.shuttlematch.domain.model.match.MatchSchedule;
import com.shuttlematch.domain.model.room.ParticipantId;
import com.shuttlematch.domain.model.room.RoomId;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;

/**
 * 試合スケジュール集約の永続化を担うリポジトリ(ドメイン層のインターフェース)。
 * 実装はインフラ層に置く。
 */
public interface MatchScheduleRepository {

    MatchSchedule save(MatchSchedule schedule);

    Optional<MatchSchedule> findByRoomId(RoomId roomId);

    /** 再生成のため既存スケジュールを削除する。 */
    void deleteByRoomId(RoomId roomId);

    /**
     * 指定セット(全コートの試合)の開始時刻と、開始した時点の在席者を記録し、更新後のスケジュールを返す。
     * {@code startedAt} が null なら開始の取り消しで、そのセットの在席の記録も消す({@code attendance} は無視)。
     * スケジュールや該当セット番号が無ければ空を返す。
     */
    Optional<MatchSchedule> startSet(
            RoomId roomId, int setNumber, OffsetDateTime startedAt, Set<ParticipantId> attendance);
}
