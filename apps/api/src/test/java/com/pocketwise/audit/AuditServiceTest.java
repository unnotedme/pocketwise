package com.pocketwise.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.pocketwise.audit.service.AuditServiceTestAccess;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditServiceTest {

    @Test
    void metadataJsonIsEscapedAndSorted() {
        String json = AuditServiceTestAccess.toJson(Map.of("b", "say \"hi\"\n", "a", "x\\y"));
        assertThat(json).isEqualTo("{\"a\":\"x\\\\y\",\"b\":\"say \\\"hi\\\"\\n\"}");
    }

    @Test
    void emptyMetadataIsEmptyObject() {
        assertThat(AuditServiceTestAccess.toJson(Map.of())).isEqualTo("{}");
    }
}
