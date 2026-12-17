package pu.fmi.modelrent.homework.hw2;

import static org.assertj.core.api.Assertions.assertThat;

import net.bytebuddy.matcher.StringMatcher;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.external.BillingService;
import pu.fmi.modelrent.external.NotificationService;
import pu.fmi.modelrent.external.PaymentDeclinedException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;
import pu.fmi.modelrent.repository.ModelRepositoryTest;
import pu.fmi.modelrent.service.JobService;
import pu.fmi.modelrent.service.PriceCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
/**
 * Домашна работа 2: Поддръжката на ModelRent.
 *
 * <p>Всички тестове от домашното се пишат в този клас. Полетата, анотациите, {@code @BeforeEach} и
 * помощните методи ги добавяте вие. Пример за тест към тикет: {@link TicketExampleTest}.
 */

@ExtendWith(MockitoExtension.class)
class JobServiceTicketsTest {

  private JobService jobService;

  @Mock
  private BillingService billingService;

  @Mock
  private NotificationService notificationService;


  @BeforeEach
  void setUp(){
    jobService = new JobService(
            new ModelRepository(),
            new PriceCalculator(),
            notificationService,
            billingService
    );
  }

  // ==================== Част 1. Тестът, на който никой не вярва ====================

  // 1а. Пуснете теста completeJobTest. Той се изпълнява 50 пъти, всички опити едновременно.
  //     Обяснете защо е бавен и защо понякога пада:
  //     напишете отговора като коментар над вашия тест от 1б.



  /*
   * От всички 50 изпълнения 5 се провалиха с грешка "Payment declined".
   * Тестът е бавен, защото използваме реалната логика на BillingService
   * и NotificationService, където чрез Thread.sleep() се изчакват
   * общо 3,5 секунди при успешно изпълнение.
   * Непредвидимостта идва от случайния отказ на плащане чрез bank.nextInt(10).
   */

  // 1б. Вашият тест: бърз и винаги с един и същ резултат.
  @RepeatedTest(50)
  void testThatJobIsCompletedSuccessfully(){
    Client ana = new Client("Ана", Role.STUDENT);

    Job job = jobService.submitJob(ana, "maritsa-small-1", 10_000);

    jobService.startJob(job.getId());


    jobService.completeJob(job.getId());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);

    assertThat(job.getModel().isBusy()).isFalse();

    assertThat(job.getClient().getUsedTokensThisMonth()).isEqualTo(10_000L);
    verify(billingService, times(1)).charge(ana, job.getPrice());
    verifyNoMoreInteractions(billingService);

    verify(notificationService).send(ana, "Job #1 completed");
  }

  // ==================== Част 2. Пощенската кутия: основателно или не? ====================

  // Тикет #101: НЕОСНОВАТЕЛНО - задачата остава RUNNING и моделът е зает, но токени не се изразходват и имейл не се изпраша
  @Test
  void testThatPaymentIsDeclined(){
    Client ana = spy(new Client("Ана", Role.STUDENT));
    Job job = jobService.submitJob(ana, "maritsa-small-1", 10_000);
    jobService.startJob(job.getId());

    doThrow(new PaymentDeclinedException("Card declined"))
            .when(billingService)
            .charge(ana, job.getPrice());

    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
            .isExactlyInstanceOf(ModelRentException.class)
            .hasMessage("Payment declined");

    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();

    verify(billingService).charge(ana, job.getPrice());
    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);
  }

  // Тикет #102: НЕОСНОВАТЕЛНО - задачата е безплатна и няма опит за плащане.
  @Test
  void testThatFreeJobDoesNotChargeClient() {
    Client maria = new Client("Мария", Role.PHD);

    Job job = jobService.submitJob(
            maria,
            "maritsa-small-1",
            1
    );

    jobService.startJob(job.getId());

    assertThat(job.getPrice()).isEqualByComparingTo("0.00");


    jobService.completeJob(job.getId());


    verify(billingService, never()).charge(any(), any());

    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);

    verify(notificationService).send(maria, "Job #1 completed");
  }


  // Тикет #103: НЕОСНОВАТЕЛНО - задачата е приключена успешно и клиентът е таксуван въпреки неуспешното изпращане на имейл.
  @Test
  void testThatJobIsCompletedWhenNotificationFails() {


    Client georgi = new Client("Георги", Role.PARTNER);

    Job job = jobService.submitJob(
            georgi,
            "maritsa-small-1",
            10_000
    );

    jobService.startJob(job.getId());

    doThrow(new RuntimeException("Email server is down"))
            .when(notificationService)
            .send(georgi, "Job #1 completed");

    assertThatNoException().isThrownBy(
            () -> jobService.completeJob(job.getId())
    );


    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(georgi.getUsedTokensThisMonth()).isEqualTo(10_000L);
    assertThat(job.getPrice()).isEqualByComparingTo("1.00");

    verify(billingService).charge(georgi, job.getPrice());
    verify(notificationService).send(georgi, "Job #1 completed");
  }

  // Тикет #104: НЕОСНОВАТЕЛНО - направени са два опита за плащане, но само вторият е успешен и токените са отчетени веднъж.
  @Test
  void testThatSecondPaymentAttemptIsSuccessful() {

    // Arrange
    Client ana = spy(new Client("Ана", Role.STUDENT));

    Job job = jobService.submitJob(
            ana,
            "maritsa-small-1",
            10_000
    );

    jobService.startJob(job.getId());

    doThrow(new PaymentDeclinedException("Card declined"))
            .doNothing()
            .when(billingService)
            .charge(ana, job.getPrice());

    // First attempt
    assertThatThrownBy(() -> jobService.completeJob(job.getId()))
            .isExactlyInstanceOf(ModelRentException.class)
            .hasMessage("Payment declined");

    assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
    assertThat(job.getModel().isBusy()).isTrue();
    assertThat(ana.getUsedTokensThisMonth()).isZero();

    verify(ana, never()).addUsedTokens(anyLong());
    verifyNoInteractions(notificationService);

    // Second attempt
    jobService.completeJob(job.getId());

    // Assert
    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(job.getModel().isBusy()).isFalse();
    assertThat(ana.getUsedTokensThisMonth()).isEqualTo(10_000L);

    verify(billingService, times(2)).charge(ana, job.getPrice());
    verify(ana, times(1)).addUsedTokens(10_000L);
    verify(notificationService, times(1)).send(ana, "Job #1 completed");

    verifyNoMoreInteractions(billingService, notificationService);
  }


  // Тикет #105: ОСНОВАТЕЛНО - въпреки че задачата е безплатна, използваният токен се отчита към месечната квота.
  @Test
  void testThatFreeJobStillIncreasesUsedTokens() {

    // Arrange
    Client maria = new Client("Мария", Role.PHD);

    Job job = jobService.submitJob(
            maria,
            "maritsa-small-1",
            1
    );

    jobService.startJob(job.getId());

    assertThat(job.getPrice()).isEqualByComparingTo("0.00");
    assertThat(maria.getUsedTokensThisMonth()).isZero();

    // Act
    jobService.completeJob(job.getId());

    // Assert
    assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETED);
    assertThat(maria.getUsedTokensThisMonth()).isEqualTo(1L);

    verifyNoInteractions(billingService);
  }
}
