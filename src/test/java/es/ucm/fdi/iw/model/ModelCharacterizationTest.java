package es.ucm.fdi.iw.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.Query;

import org.junit.Test;

public class ModelCharacterizationTest {

	@Test
	public void userAccessorsAndDefaults() {
		User u = new User();
		assertEquals(0L, u.getId());
		assertEquals(0, u.getEnabled());
		assertTrue(u.getVotes().isEmpty());
		assertTrue(u.getQuestions().isEmpty());
		assertTrue(u.getGroups().isEmpty());
		u.setId(7);
		u.setLogin("bob");
		u.setPassword("pw");
		u.setRoles("user,admin");
		u.setEnabled((byte) 1);
		assertEquals(7L, u.getId());
		assertEquals("bob", u.getLogin());
		assertEquals("pw", u.getPassword());
		assertEquals("user,admin", u.getRoles());
		assertEquals(1, u.getEnabled());
		assertTrue(u.toString().startsWith("User [id=7, login=bob, password="));
		assertTrue(u.toString().endsWith("roles=user,admin, enabled=1]"));
		List<Vote> votes = Collections.emptyList();
		u.setVotes(votes);
		assertSame(votes, u.getVotes());
		List<Question> qs = Collections.emptyList();
		u.setQuestions(qs);
		assertSame(qs, u.getQuestions());
		List<CGroup> gs = Collections.emptyList();
		u.setGroups(gs);
		assertSame(gs, u.getGroups());
	}

	@Test
	public void userHasRoleIsCaseInsensitiveAndExact() {
		User u = new User();
		u.setRoles("user,Admin");
		assertTrue(u.hasRole("admin"));
		assertTrue(u.hasRole("USER"));
		assertFalse(u.hasRole("adm"));
		assertFalse(u.hasRole("user,Admin"));
		u.setRoles("user, admin"); // no trimming
		assertFalse(u.hasRole("admin"));
	}

	@Test(expected = NullPointerException.class)
	public void userHasRoleWithNullRolesThrows() {
		new User().hasRole("admin");
	}

	@Test
	public void voteAccessors() {
		Vote v = new Vote();
		User u = new User();
		Question q = new Question();
		Timestamp t = new Timestamp(1000L);
		v.setId(3);
		v.setVoter(u);
		v.setQuestion(q);
		v.setValue(55);
		v.setTime(t);
		v.setLast(true);
		assertEquals(3L, v.getId());
		assertSame(u, v.getVoter());
		assertSame(q, v.getQuestion());
		assertEquals(55, v.getValue());
		assertSame(t, v.getTime());
		assertTrue(v.isLast());
	}

	@Test
	public void latestVotesForQuestionFormatsJson() {
		EntityManager em = mock(EntityManager.class);
		Query query = mock(Query.class);
		when(em.createNamedQuery("Vote.allLastByQuestion")).thenReturn(query);
		when(query.setParameter(anyString(), any())).thenReturn(query);
		when(query.getResultList()).thenReturn(Arrays.asList(
				new Object[] { 1L, 11 }, new Object[] { 3L, 33 }), Collections.emptyList());

		Question q1 = new Question();
		q1.setId(5);
		Question q2 = new Question();
		q2.setId(6);
		assertEquals("{\"vote\": {\"q_5\": {\"1\": 11,\"3\": 33},\"q_6\": {}}}",
				Vote.latestVotesForQuestion(em, q1, q2));
		assertEquals("{\"vote\": {}}", Vote.latestVotesForQuestion(em));
	}

	@Test
	public void questionAccessors() {
		Question q = new Question();
		User author = new User();
		CGroup g = new CGroup();
		Timestamp t = new Timestamp(2000L);
		List<Vote> votes = Collections.emptyList();
		assertNull(q.getVotes());
		q.setId(9);
		q.setText("hola");
		q.setPoll(true);
		q.setAuthor(author);
		q.setGroup(g);
		q.setVotes(votes);
		q.setTime(t);
		assertEquals(9L, q.getId());
		assertEquals("hola", q.getText());
		assertTrue(q.isPoll());
		assertSame(author, q.getAuthor());
		assertSame(g, q.getGroup());
		assertSame(votes, q.getVotes());
		assertSame(t, q.getTime());
	}

	@Test
	public void cgroupAccessorsAndToString() {
		CGroup g = new CGroup();
		assertTrue(g.getQuestions().isEmpty());
		assertTrue(g.getParticipants().isEmpty());
		assertNull(g.getCode());
		g.setId(4);
		g.setCode("000123");
		assertEquals(4L, g.getId());
		assertEquals("000123", g.getCode());
		assertEquals("CGroup [id=4, code=000123]", g.toString());
		List<Question> qs = Collections.emptyList();
		g.setQuestions(qs);
		assertSame(qs, g.getQuestions());
		List<User> ps = Collections.emptyList();
		g.setParticipants(ps);
		assertSame(ps, g.getParticipants());
	}

	@Test
	public void randomIdIsSixDigits() {
		assertTrue(CGroup.createRandomId().matches("[0-9]{6}"));
	}

	@Test
	public void viewsPublicIsInstantiable() {
		assertTrue(new Views() != null);
		assertTrue(new Views.Public() != null);
	}
}
