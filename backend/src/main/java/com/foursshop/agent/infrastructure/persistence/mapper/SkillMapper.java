package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.SkillRow;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * Database access for enabled Agent Skill metadata.
 *
 * <p>The mapper returns lightweight catalogue rows only. Full Skill instructions
 * and tools are not loaded into every model prompt.</p>
 */
@Mapper
public interface SkillMapper {

    /**
     * Loads the enabled Skill catalogue in deterministic priority order.
     *
     * @return enabled Skill rows; an empty list means no database Skills are configured
     * @implNote Called once by {@code SkillRegistry} during Spring bean initialization.
     *           The result is cached in the registry for fast per-message matching.
     */
    List<SkillRow> findEnabledSkills();
}
