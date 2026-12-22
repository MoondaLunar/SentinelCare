package com.sentinelcare.security;

import com.sentinelcare.entity.AuditEntry;
import com.sentinelcare.entity.ConsentRecord;
import com.sentinelcare.entity.ConsultNote;
import com.sentinelcare.entity.Patient;
import com.sentinelcare.repository.AuditEntryRepository;
import com.sentinelcare.repository.ConsentRecordRepository;
import com.sentinelcare.repository.ConsultNoteRepository;
import com.sentinelcare.repository.PatientRepository;
import com.sentinelcare.service.AuditService;
import com.sentinelcare.service.ConsentService;
import com.sentinelcare.service.ConsultNoteService;
import com.sentinelcare.service.PatientAuthorizationService;
import com.sentinelcare.service.PatientService;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class SecurityCleanupTest {

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private ConsentRecordRepository consentRecordRepository;

    @Mock
    private ConsultNoteRepository consultNoteRepository;

    @Mock
    private AuditEntryRepository auditEntryRepository;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anonymousUsersCannotAccessPatientData() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        PatientService patientService = new PatientService(patientRepository, authorizationService);

        SecurityContextHolder.clearContext();

        assertTrue(patientService.getVisiblePatients(null).isEmpty());
        assertTrue(patientService.getVisiblePatients("   ").isEmpty());
        assertFalse(patientService.canAccessPatient(42L));
    }

    @Test
    void clinicianCannotAccessOtherCliniciansPatient() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        PatientService patientService = new PatientService(patientRepository, authorizationService);

        Patient patient = new Patient("Other patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-b");
        when(patientRepository.findById(99L)).thenReturn(Optional.of(patient));

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("clinician-a").password("secret").authorities(new SimpleGrantedAuthority("ROLE_CLINICIAN")).build(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CLINICIAN"))
            )
        );

        assertFalse(patientService.canAccessPatient(99L));
        assertTrue(patientService.getVisiblePatients("clinician-a").isEmpty());
    }

    @Test
    void clinicianCannotAccessOtherCliniciansConsentRecords() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        ConsentService consentService = new ConsentService(consentRecordRepository, authorizationService);

        when(consentRecordRepository.findByPatientAssignedClinician("clinician-a")).thenReturn(List.of());

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("clinician-a").password("secret").authorities(new SimpleGrantedAuthority("ROLE_CLINICIAN")).build(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CLINICIAN"))
            )
        );

        assertTrue(consentService.getAllConsents().isEmpty());
        assertTrue(consentService.getActiveConsents().isEmpty());
        // getActiveConsents() delegates to getAllConsents(), so the scoped lookup runs twice.
        verify(consentRecordRepository, times(2)).findByPatientAssignedClinician("clinician-a");
        verify(consentRecordRepository, never()).findAll();
        verify(consentRecordRepository, never()).findByPatientAssignedClinician("clinician-b");
    }

    @Test
    void clinicianCannotAccessOtherCliniciansConsultNotes() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        ConsultNoteService consultNoteService = new ConsultNoteService(consultNoteRepository, authorizationService);

        when(consultNoteRepository.findByPatientAssignedClinician("clinician-a")).thenReturn(List.of());

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("clinician-a").password("secret").authorities(new SimpleGrantedAuthority("ROLE_CLINICIAN")).build(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CLINICIAN"))
            )
        );

        assertTrue(consultNoteService.getAllNotes().isEmpty());
        verify(consultNoteRepository).findByPatientAssignedClinician("clinician-a");
        verify(consultNoteRepository, never()).findAll();
        verify(consultNoteRepository, never()).findByPatientAssignedClinician("clinician-b");
    }

    @Test
    void clinicianCannotReadAuditForOtherCliniciansPatients() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        AuditService auditService = new AuditService(auditEntryRepository, authorizationService, patientRepository);

        Patient patient = new Patient("Other patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-b");

        when(patientRepository.findByAssignedClinician("clinician-a")).thenReturn(List.of());
        when(patientRepository.findById(12L)).thenReturn(Optional.of(patient));

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("clinician-a").password("secret").authorities(new SimpleGrantedAuthority("ROLE_CLINICIAN")).build(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CLINICIAN"))
            )
        );

        assertTrue(auditService.getAllEntries().isEmpty());
        assertTrue(auditService.getEntriesForEntity("Patient", 12L).isEmpty());
        verify(patientRepository).findByAssignedClinician("clinician-a");
        verifyNoInteractions(auditEntryRepository);
    }

    private void authenticateClinician() {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("clinician-a").password("secret").roles("CLINICIAN").build(),
                null, List.of(new SimpleGrantedAuthority("ROLE_CLINICIAN"))));
    }

    @Test
    void assignedClinicianReceivesConsentsAndConsultNotes() {
        authenticateClinician();
        PatientAuthorizationService authorization = new PatientAuthorizationService(patientRepository);
        Patient patient = new Patient("Assigned patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-a");
        ConsentRecord consent = new ConsentRecord(patient, "treatment", true, "clinic");
        ConsultNote note = new ConsultNote(patient, "clinician-a", "note");
        when(consentRecordRepository.findByPatientAssignedClinician("clinician-a")).thenReturn(List.of(consent));
        when(consultNoteRepository.findByPatientAssignedClinician("clinician-a")).thenReturn(List.of(note));

        ConsentService consents = new ConsentService(consentRecordRepository, authorization);
        assertEquals(List.of(consent), consents.getAllConsents());
        assertEquals(List.of(consent), consents.getActiveConsents());
        assertEquals(List.of(note), new ConsultNoteService(consultNoteRepository, authorization).getAllNotes());
        verify(consentRecordRepository, never()).findAll();
        verify(consultNoteRepository, never()).findAll();
    }

    @Test
    void assignedClinicianReceivesPatientAuditEntries() {
        authenticateClinician();
        Patient patient = new Patient("Assigned patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-a");
        ReflectionTestUtils.setField(patient, "id", 12L);
        AuditEntry entry = new AuditEntry("clinician-a", "READ", "Patient", 12L, "Viewed record");
        when(patientRepository.findById(12L)).thenReturn(Optional.of(patient));
        when(auditEntryRepository.findByEntityTypeAndEntityId("Patient", 12L)).thenReturn(List.of(entry));
        AuditService audit = new AuditService(auditEntryRepository,
            new PatientAuthorizationService(patientRepository), patientRepository);

        assertEquals(List.of(entry), audit.getEntriesForEntity("Patient", 12L));
        verify(auditEntryRepository, never()).findAll();
    }

    @Test
    void consultNoteAuthorshipComesFromAuthenticatedIdentity() {
        authenticateClinician();
        Patient patient = new Patient("Assigned patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-a");
        ReflectionTestUtils.setField(patient, "id", 12L);
        when(patientRepository.findById(12L)).thenReturn(Optional.of(patient));
        when(consultNoteRepository.save(any(ConsultNote.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ConsultNote submitted = new ConsultNote(patient, "forged-author", "note");
        ConsultNoteService notes = new ConsultNoteService(consultNoteRepository,
            new PatientAuthorizationService(patientRepository));

        ConsultNote saved = notes.createNote(submitted);
        assertEquals("clinician-a", saved.getProviderName());
        assertSame(patient, saved.getPatient());
        assertEquals("note", saved.getNoteText());
        verify(consultNoteRepository).save(saved);
    }

    @Test
    void unauthorizedConsultNoteIsNotPersisted() {
        authenticateClinician();
        Patient patient = new Patient("Other patient", LocalDate.of(1980, 1, 1), "Asthma", "notes");
        patient.setAssignedClinician("clinician-b");
        ReflectionTestUtils.setField(patient, "id", 12L);
        when(patientRepository.findById(12L)).thenReturn(Optional.of(patient));
        ConsultNoteService notes = new ConsultNoteService(consultNoteRepository,
            new PatientAuthorizationService(patientRepository));

        assertThrows(SecurityException.class, () -> notes.createNote(new ConsultNote(patient, "clinician-b", "note")));
        verifyNoInteractions(consultNoteRepository);
    }

    @Test
    void invalidJwtFailsCleanly() throws Exception {
        JwtTokenService jwtTokenService = mock(JwtTokenService.class);
        UserDetailsService userDetailsService = username -> User.withUsername(username).password("pw").roles("ADMIN").build();
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenService, userDetailsService);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("Authorization")).thenReturn("Bearer bad-token");
        when(jwtTokenService.extractUsername("bad-token")).thenThrow(new MalformedJwtException("bad token"));

        filter.doFilter(request, response, chain);

        verify(response).sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired JWT");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void expiredJwtFailsCleanly() throws Exception {
        JwtTokenService jwtTokenService = mock(JwtTokenService.class);
        UserDetailsService userDetailsService = username -> User.withUsername(username).password("pw").roles("ADMIN").build();
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenService, userDetailsService);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("Authorization")).thenReturn("Bearer expired-token");
        when(jwtTokenService.extractUsername("expired-token")).thenThrow(new IllegalArgumentException("expired"));

        filter.doFilter(request, response, chain);

        verify(response).sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired JWT");
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void adminRetainsAccessAndMissingAuthenticationDoesNotFallbackToFindAll() {
        PatientAuthorizationService authorizationService = new PatientAuthorizationService(patientRepository);
        PatientService patientService = new PatientService(patientRepository, authorizationService);

        Patient patient = new Patient("Admin patient", LocalDate.of(1975, 5, 9), "Migraine", "notes");
        when(patientRepository.findAll()).thenReturn(List.of(patient));

        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                User.withUsername("admin").password("secret").authorities(new SimpleGrantedAuthority("ROLE_ADMIN")).build(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
            )
        );

        assertEquals(1, patientService.getVisiblePatients("admin").size());
        assertTrue(patientService.canAccessPatient(1L));

        SecurityContextHolder.clearContext();
        assertTrue(patientService.getVisiblePatients(null).isEmpty());
    }
}
