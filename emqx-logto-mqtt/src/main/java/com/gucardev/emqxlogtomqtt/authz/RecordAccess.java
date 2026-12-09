package com.gucardev.emqxlogtomqtt.authz;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** A rule too long for an annotation string lives in a bean: {@code @recordAccess.isOwner(#id, authentication)}. */
@Component("recordAccess")
public class RecordAccess {

    private final DemoRecordService records;

    public RecordAccess(DemoRecordService records) {
        this.records = records;
    }

    public boolean isOwner(String id, Authentication authentication) {
        return records.find(id).map(r -> r.ownerName().equals(authentication.getName())).orElse(false);
    }
}
