package com.foursshop.agent.domain.skill;

import com.foursshop.agent.infrastructure.persistence.mapper.SkillMapper;
import com.foursshop.agent.infrastructure.persistence.record.SkillRow;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Unit tests for database-backed Skill matching. */
class SkillRegistryTest {
    /** Verifies that the most specific matching trigger wins. Called by JUnit 5. */
    @Test
    void resolveShouldSelectMostSpecificSkill() {
        SkillMapper mapper = mock(SkillMapper.class);
        when(mapper.findEnabledSkills()).thenReturn(List.of(
                new SkillRow("vehicle-sales", "SALES", "车型咨询", "车|车型|买车", "vehicle.search", ""),
                new SkillRow("test-drive", "SALES", "试驾预约", "试驾|预约试驾", "test-drive.availability", "model_code|preferred_time")
        ));
        SkillRegistry registry = new SkillRegistry(mapper);
        assertEquals("test-drive", registry.resolve("我想预约试驾").orElseThrow().id());
    }

    /** Verifies that an unmatched request does not invent a Skill. Called by JUnit 5. */
    @Test
    void resolveShouldReturnEmptyWhenNoSkillMatches() {
        SkillMapper mapper = mock(SkillMapper.class);
        when(mapper.findEnabledSkills()).thenReturn(List.of());
        SkillRegistry registry = new SkillRegistry(mapper);
        assertTrue(registry.resolve("你好").isEmpty());
    }
}
