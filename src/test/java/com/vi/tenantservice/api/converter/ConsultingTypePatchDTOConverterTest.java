package com.vi.tenantservice.api.converter;

import static org.assertj.core.api.Assertions.assertThat;

import com.vi.tenantservice.api.model.ConsultingTypePatchDTO;
import com.vi.tenantservice.api.model.NewMessageDTO;
import com.vi.tenantservice.api.model.NotificationsDTO;
import com.vi.tenantservice.api.model.TeamSessionsDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.FullConsultingTypeResponseDTO;
import com.vi.tenantservice.consultingtypeservice.generated.web.model.WelcomeMessageDTO;
import org.jeasy.random.EasyRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ConsultingTypePatchDTOConverterTest {

  @InjectMocks ConsultingTypePatchDTOConverter consultingTypePatchDTOConverter;

  @Test
  void convertExtendedTenantSettings_Should_ConvertConsultingTypeSettings() {

    // given
    FullConsultingTypeResponseDTO fullConsultingTypeResponseDTO =
        new FullConsultingTypeResponseDTO();
    fullConsultingTypeResponseDTO.languageFormal(true);
    fullConsultingTypeResponseDTO.setIsVideoCallAllowed(true);
    fullConsultingTypeResponseDTO.setWelcomeMessage(
        new WelcomeMessageDTO().sendWelcomeMessage(true).welcomeMessageText("welcome"));
    fullConsultingTypeResponseDTO.setSendFurtherStepsMessage(true);

    // when
    ConsultingTypePatchDTO consultingTypePatchDTO =
        consultingTypePatchDTOConverter.convertConsultingTypePatchDTO(
            fullConsultingTypeResponseDTO);

    // then
    assertThat(consultingTypePatchDTO.getWelcomeMessage().getWelcomeMessageText())
        .isEqualTo("welcome");
    assertThat(consultingTypePatchDTO.getWelcomeMessage().getSendWelcomeMessage()).isTrue();
    assertThat(consultingTypePatchDTO.getIsVideoCallAllowed()).isTrue();
    assertThat(consultingTypePatchDTO.getLanguageFormal()).isTrue();
    assertThat(consultingTypePatchDTO.getSendFurtherStepsMessage()).isTrue();
  }

  @Test
  void convertExtendedTenantSettings_Should_NotConvertNotificationsIfItsNull() {

    // given
    FullConsultingTypeResponseDTO fullConsultingTypeResponseDTO =
        new FullConsultingTypeResponseDTO();
    fullConsultingTypeResponseDTO.languageFormal(true);
    fullConsultingTypeResponseDTO.setIsVideoCallAllowed(true);
    fullConsultingTypeResponseDTO.setWelcomeMessage(
        new WelcomeMessageDTO().sendWelcomeMessage(true).welcomeMessageText("welcome"));
    fullConsultingTypeResponseDTO.setSendFurtherStepsMessage(true);

    // when
    ConsultingTypePatchDTO consultingTypePatchDTO =
        consultingTypePatchDTOConverter.convertConsultingTypePatchDTO(
            fullConsultingTypeResponseDTO);

    // then
    assertThat(consultingTypePatchDTO.getWelcomeMessage().getWelcomeMessageText())
        .isEqualTo("welcome");
    assertThat(consultingTypePatchDTO.getWelcomeMessage().getSendWelcomeMessage()).isTrue();
    assertThat(consultingTypePatchDTO.getIsVideoCallAllowed()).isTrue();
    assertThat(consultingTypePatchDTO.getLanguageFormal()).isTrue();
    assertThat(consultingTypePatchDTO.getSendFurtherStepsMessage()).isTrue();
  }

  @Test
  void emptyNestedObjectsCarryNoChangesAndAnExplicitFalseIsPreserved() {
    var requested =
        new ConsultingTypePatchDTO()
            .welcomeMessage(new com.vi.tenantservice.api.model.WelcomeMessageDTO())
            .notifications(
                new NotificationsDTO()
                    .teamSessions(new TeamSessionsDTO().newMessage(new NewMessageDTO())));
    assertThat(consultingTypePatchDTOConverter.changes(null, requested)).isEmpty();

    requested.getNotifications().getTeamSessions().getNewMessage().setAllTeamConsultants(false);
    var patch = consultingTypePatchDTOConverter.changes(null, requested).orElseThrow();
    assertThat(patch.getNotifications().getTeamSessions().getNewMessage().getAllTeamConsultants())
        .isFalse();
    assertThat(patch.getWelcomeMessage()).isNull();
    var saved = new FullConsultingTypeResponseDTO().notifications(patch.getNotifications());
    assertThat(consultingTypePatchDTOConverter.changes(saved, requested)).isEmpty();
    assertThat(
            consultingTypePatchDTOConverter.convertConsultingTypePatchDTO(saved).getNotifications())
        .isEqualTo(requested.getNotifications());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void editingOnlyTheWelcomeTextKeepsTheDeliveryChoice(boolean enabled) {
    var stored =
        new FullConsultingTypeResponseDTO()
            .welcomeMessage(
                new WelcomeMessageDTO().sendWelcomeMessage(enabled).welcomeMessageText("hello"));
    var requested =
        new ConsultingTypePatchDTO()
            .welcomeMessage(
                new com.vi.tenantservice.api.model.WelcomeMessageDTO()
                    .welcomeMessageText("welcome"));

    var patch = consultingTypePatchDTOConverter.changes(stored, requested).orElseThrow();

    assertThat(patch.getWelcomeMessage().getSendWelcomeMessage()).isEqualTo(enabled);
    assertThat(patch.getWelcomeMessage().getWelcomeMessageText()).isEqualTo("welcome");
    assertThat(stored.getWelcomeMessage().getWelcomeMessageText()).isEqualTo("hello");
    var saved = new FullConsultingTypeResponseDTO().welcomeMessage(patch.getWelcomeMessage());
    assertThat(consultingTypePatchDTOConverter.changes(saved, requested)).isEmpty();
  }

  @Test
  void convertToConsultingTypeServiceModel_Should_ConvertAllSettings() {

    // given
    ConsultingTypePatchDTO source = new EasyRandom().nextObject(ConsultingTypePatchDTO.class);

    // when
    com.vi.tenantservice.consultingtypeservice.generated.web.model.ConsultingTypePatchDTO target =
        consultingTypePatchDTOConverter.convertToConsultingTypeServiceModel(source);

    // then
    assertThat(target.getNotifications())
        .usingRecursiveComparison()
        .isEqualTo(source.getNotifications());
    assertThat(target.getLanguageFormal()).isEqualTo(source.getLanguageFormal());
    assertThat(target.getWelcomeMessage().getSendWelcomeMessage())
        .isEqualTo(source.getWelcomeMessage().getSendWelcomeMessage());
    assertThat(target.getIsVideoCallAllowed()).isEqualTo(source.getIsVideoCallAllowed());
    assertThat(target.getSendFurtherStepsMessage()).isEqualTo(source.getSendFurtherStepsMessage());
  }
}
