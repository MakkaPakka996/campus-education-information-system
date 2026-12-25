package edu.bsu.campus;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class DataMaskingTest {
  @Test
  void namesKeepOneUnicodeCodePointWithoutExposingSingleCharacterNames() {
    assertThat(DataMasking.maskName("Zhang KaiLin")).isEqualTo("Z***");
    assertThat(DataMasking.maskName("张三")).isEqualTo("张***");
    assertThat(DataMasking.maskName("😀 Name")).isEqualTo("😀***");
    assertThat(DataMasking.maskName("张")).isEqualTo("***");
    assertThat(DataMasking.maskName("😀")).isEqualTo("***");
  }

  @Test
  void emailMasksTheDomainAndDoesNotExposeAOneCharacterLocalPart() {
    assertThat(DataMasking.maskEmail("student@example.test")).isEqualTo("s***@***");
    assertThat(DataMasking.maskEmail("s@example.test")).isEqualTo("***@***");
    assertThat(DataMasking.maskEmail("not-an-email")).isEqualTo("***");
    assertThat(DataMasking.maskEmail("two@@example.test")).isEqualTo("***");
    assertThat(DataMasking.maskEmail("@example.test")).isEqualTo("***");
  }

  @Test
  void shortIdentifiersAreFullyMaskedAndLongerOnesRetainOnlyTheSuffix() {
    for (String value : new String[] {"1", "12", "123", "1234"})
      assertThat(DataMasking.maskNumber(value)).isEqualTo("****");
    assertThat(DataMasking.maskNumber("S20260001")).isEqualTo("****0001");
    assertThat(DataMasking.maskNumber("😀1234")).isEqualTo("****1234");
  }

  @Test
  void phonesUseOnlyTheLastFourDigitsAndHandleMissingValues() {
    assertThat(DataMasking.maskPhone("+375 (29) 123-45-67")).isEqualTo("****4567");
    assertThat(DataMasking.maskPhone("1234")).isEqualTo("****");
    assertThat(DataMasking.maskPhone("unknown")).isEqualTo("****");
    assertThat(DataMasking.maskPhone(null)).isNull();
    assertThat(DataMasking.maskPhone("")).isEmpty();
    assertThat(DataMasking.maskName(null)).isNull();
    assertThat(DataMasking.maskEmail(null)).isNull();
    assertThat(DataMasking.maskNumber(null)).isNull();
  }

  @Test
  void defaultsDependOnSubjectAndBusinessScope() {
    UUID subject = UUID.randomUUID();
    for (Access.Role role : Access.Role.values()) {
      var self = new Access.Principal(subject, role, 0, false);
      var own =
          new DataMasking.View(
              self, DataMasking.Scope.ACCOUNT, DataMasking.Disclosure.DEFAULT, null);
      assertThat(own.visibility(subject)).isEqualTo(DataMasking.Visibility.FULL);
      assertThat(own.name(subject, "Original Name")).isEqualTo("Original Name");
    }
    var registrar = new Access.Principal(UUID.randomUUID(), Access.Role.REGISTRAR, 0, false);
    var admin = new Access.Principal(UUID.randomUUID(), Access.Role.ADMIN, 0, false);
    var teacher = new Access.Principal(UUID.randomUUID(), Access.Role.TEACHER, 0, false);
    assertThat(
            new DataMasking.View(
                    admin, DataMasking.Scope.ACADEMIC, DataMasking.Disclosure.DEFAULT, null)
                .visibility(subject))
        .isEqualTo(DataMasking.Visibility.MASKED);
    assertThat(
            new DataMasking.View(
                    registrar, DataMasking.Scope.ACADEMIC, DataMasking.Disclosure.DEFAULT, null)
                .visibility(subject))
        .isEqualTo(DataMasking.Visibility.FULL);
    assertThat(
            new DataMasking.View(
                    registrar, DataMasking.Scope.ACCOUNT, DataMasking.Disclosure.DEFAULT, null)
                .visibility(subject))
        .isEqualTo(DataMasking.Visibility.MASKED);
    assertThat(
            new DataMasking.View(
                    teacher, DataMasking.Scope.TEACHING, DataMasking.Disclosure.DEFAULT, null)
                .visibility(subject))
        .isEqualTo(DataMasking.Visibility.FULL);
    assertThat(
            new DataMasking.View(
                    teacher, DataMasking.Scope.ACADEMIC, DataMasking.Disclosure.DEFAULT, null)
                .visibility(subject))
        .isEqualTo(DataMasking.Visibility.MASKED);
  }

  @Test
  void generatedPlaceholdersCannotBeSubmittedAsOriginalPersonalData() {
    for (String value : new String[] {"Z***", "s***@***", "****4567", "****"})
      assertThatThrownBy(() -> DataMasking.requireClearInput(value))
          .isInstanceOf(ApiException.class);
    assertThatCode(() -> DataMasking.requireClearInput("Original Name", "real@example.test", null))
        .doesNotThrowAnyException();
  }
}
