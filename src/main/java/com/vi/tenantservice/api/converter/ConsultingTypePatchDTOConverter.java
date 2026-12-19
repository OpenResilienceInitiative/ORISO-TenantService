package com.vi.tenantservice.api.converter;

import static org.apache.commons.lang3.ObjectUtils.firstNonNull;

import com.vi.tenantservice.api.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.api.model.NewMessageDTO;
import com.vi.tenantservice.api.model.NotificationsDTO;
import com.vi.tenantservice.api.model.TeamSessionsDTO;
import com.vi.tenantservice.api.model.WelcomeMessageDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ConsultingTypePatchDTOConverter {

  public ConsultingTypePatchDTO convertConsultingTypePatchDTO(
      FullConsultingTypeResponseDTO consultingType) {
    var settings =
        new ConsultingTypePatchDTO()
            .languageFormal(consultingType.getLanguageFormal())
            .isVideoCallAllowed(consultingType.getIsVideoCallAllowed())
            .sendFurtherStepsMessage(consultingType.getSendFurtherStepsMessage())
            .welcomeMessage(new WelcomeMessageDTO());
    var welcome = consultingType.getWelcomeMessage();
    if (welcome != null) {
      settings
          .getWelcomeMessage()
          .sendWelcomeMessage(welcome.getSendWelcomeMessage())
          .welcomeMessageText(welcome.getWelcomeMessageText());
    }
    var notifications = consultingType.getNotifications();
    if (notifications != null
        && notifications.getTeamSessions() != null
        && notifications.getTeamSessions().getNewMessage() != null) {
      var notifyAll = notifications.getTeamSessions().getNewMessage().getAllTeamConsultants();
      settings.setNotifications(
          new NotificationsDTO()
              .teamSessions(
                  new TeamSessionsDTO()
                      .newMessage(new NewMessageDTO().allTeamConsultants(notifyAll))));
    }
    return settings;
  }

  /**
   * CTS replaces every patchable field. Compare only submitted values and carry the rest forward
   * from this save's snapshot. Empty nested objects must not create a type or trigger a write.
   */
  public Optional<
          com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO>
      changes(FullConsultingTypeResponseDTO current, ConsultingTypePatchDTO requested) {
    if (requested == null) {
      return Optional.empty();
    }
    var stored = current == null ? new FullConsultingTypeResponseDTO() : current;
    var before =
        new com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO()
            .languageFormal(stored.getLanguageFormal())
            .isVideoCallAllowed(stored.getIsVideoCallAllowed())
            .sendFurtherStepsMessage(stored.getSendFurtherStepsMessage())
            .welcomeMessage(stored.getWelcomeMessage())
            .notifications(stored.getNotifications());
    var patch = convertToConsultingTypeServiceModel(requested);
    patch.setLanguageFormal(firstNonNull(patch.getLanguageFormal(), before.getLanguageFormal()));
    patch.setIsVideoCallAllowed(
        firstNonNull(patch.getIsVideoCallAllowed(), before.getIsVideoCallAllowed()));
    patch.setSendFurtherStepsMessage(
        firstNonNull(patch.getSendFurtherStepsMessage(), before.getSendFurtherStepsMessage()));
    patch.setNotifications(firstNonNull(patch.getNotifications(), before.getNotifications()));
    var welcome = patch.getWelcomeMessage();
    var previous = before.getWelcomeMessage();
    if (welcome == null
        || (welcome.getSendWelcomeMessage() == null && welcome.getWelcomeMessageText() == null)) {
      patch.setWelcomeMessage(previous);
    } else if (previous != null) {
      welcome.setSendWelcomeMessage(
          firstNonNull(welcome.getSendWelcomeMessage(), previous.getSendWelcomeMessage()));
      welcome.setWelcomeMessageText(
          firstNonNull(welcome.getWelcomeMessageText(), previous.getWelcomeMessageText()));
    }
    return patch.equals(before) ? Optional.empty() : Optional.of(patch);
  }

  public com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO
      convertToConsultingTypeServiceModel(ConsultingTypePatchDTO settings) {
    var patch =
        new com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO()
            .languageFormal(settings.getLanguageFormal())
            .isVideoCallAllowed(settings.getIsVideoCallAllowed())
            .sendFurtherStepsMessage(settings.getSendFurtherStepsMessage());
    var welcome = settings.getWelcomeMessage();
    if (welcome != null) {
      patch.setWelcomeMessage(
          new com.vi.tenantservice.consultingtypeservice.generated.web.model.WelcomeMessageDTO()
              .sendWelcomeMessage(welcome.getSendWelcomeMessage())
              .welcomeMessageText(welcome.getWelcomeMessageText()));
    }
    var notifyAll =
        Optional.ofNullable(settings.getNotifications())
            .map(NotificationsDTO::getTeamSessions)
            .map(TeamSessionsDTO::getNewMessage)
            .map(NewMessageDTO::getAllTeamConsultants)
            .orElse(null);
    if (notifyAll != null) {
      var message =
          new com.vi.tenantservice.consultingtypeservice.generated.web.model.NewMessageDTO()
              .allTeamConsultants(notifyAll);
      var team =
          new com.vi.tenantservice.consultingtypeservice.generated.web.model.TeamSessionsDTO()
              .newMessage(message);
      patch.setNotifications(
          new com.vi.tenantservice.consultingtypeservice.generated.web.model.NotificationsDTO()
              .teamSessions(team));
    }
    return patch;
  }
}
