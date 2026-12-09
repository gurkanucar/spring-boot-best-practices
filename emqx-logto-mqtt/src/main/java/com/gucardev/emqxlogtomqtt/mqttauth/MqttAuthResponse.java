package com.gucardev.emqxlogtomqtt.mqttauth;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** EMQX's HTTP authenticator response: result, and (5.8+) the client's own ACL. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MqttAuthResponse(String result, @JsonProperty("is_superuser") Boolean isSuperuser, List<AclRule> acl) {

    public record AclRule(String permission, String action, String topic) {
    }

    public static MqttAuthResponse deny() {
        return new MqttAuthResponse("deny", null, null);
    }

    /** ${clientid} is EMQX's placeholder: the device may only use devices/<its own id>/... */
    public static MqttAuthResponse allowOwnSubtree() {
        return new MqttAuthResponse("allow", false, List.of(
                new AclRule("allow", "all", "devices/${clientid}/#"),
                new AclRule("deny", "all", "#")));
    }
}
