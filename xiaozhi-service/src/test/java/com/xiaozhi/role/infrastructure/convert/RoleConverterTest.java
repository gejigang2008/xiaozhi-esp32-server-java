package com.xiaozhi.role.infrastructure.convert;

import com.xiaozhi.role.dal.mysql.dataobject.RoleDO;
import com.xiaozhi.role.domain.Role;
import com.xiaozhi.role.domain.vo.AudioConfig;
import com.xiaozhi.role.domain.vo.LlmConfig;
import com.xiaozhi.role.domain.vo.MemoryStrategy;
import com.xiaozhi.role.domain.vo.VoiceConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RoleConverterTest {

    private final RoleConverter converter = new RoleConverter();

    @Test
    void toDataObjectPersistsSentinelConfigIdsAsNull() {
        Role role = new Role(
                null, 1, null, "role", null, "1", false,
                new LlmConfig(-1, 0.7, 0.9),
                new VoiceConfig(-1, -1, "voice", 1.0, 1.0),
                AudioConfig.defaults(),
                MemoryStrategy.defaults(),
                null, null);

        RoleDO dataObject = converter.toDataObject(role);

        assertThat(dataObject.getModelId()).isNull();
        assertThat(dataObject.getTtsId()).isNull();
        assertThat(dataObject.getSttId()).isNull();
    }

    @Test
    void toDataObjectKeepsPositiveConfigIds() {
        Role role = new Role(
                null, 1, null, "role", null, "1", false,
                new LlmConfig(11, 0.7, 0.9),
                new VoiceConfig(22, 33, "voice", 1.0, 1.0),
                AudioConfig.defaults(),
                MemoryStrategy.defaults(),
                null, null);

        RoleDO dataObject = converter.toDataObject(role);

        assertThat(dataObject.getModelId()).isEqualTo(11);
        assertThat(dataObject.getTtsId()).isEqualTo(22);
        assertThat(dataObject.getSttId()).isEqualTo(33);
    }
}
