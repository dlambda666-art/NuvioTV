#!/usr/bin/env python3
"""Le contrôle est lui-même contrôlé, à chaque publication, avant les tests de Frank."""
import contextlib, io, os, shutil, sys, tempfile, unittest
from xml.sax.saxutils import quoteattr as q
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import controle as C

MSG = 'expected:<0> but was:<196608>'
LISTE = {'connus': [{'test': 'a.Alloc | fuite', 'message': MSG, 'titre': 'Mémoire', 'accepte': 'David'}], 'repares': [{'test': 'a.Doc | vide', 'titre': 'Docteur'}]}
PREVUS = [('a.Alloc | fuite', ''), ('a.Doc | vide', ''), ('a.Vf | vfq', ''), ('a.Vf | vieux', 'IGNORE')]


class Controle(unittest.TestCase):
    def setUp(self): self.d = tempfile.mkdtemp()
    def tearDown(self): shutil.rmtree(self.d)

    def passage(self, retire=(), **k):
        """Un passage normal : le défaut connu échoue, le reste va bien. k change l'état d'un test."""
        cas = {'Alloc.fuite': MSG, 'Doc.vide': 'ok', 'Vf.vfq': 'ok', 'Vf.vieux': 'SKIP'}
        cas.update({x.replace('_', '.', 1): v for x, v in k.items()})
        for x in retire: del cas[x]
        par = {}
        for x, v in cas.items(): par.setdefault(x.split('.')[0], []).append((x.split('.')[1], v))
        for cl, l in par.items():
            corps = ''.join(f'<testcase classname="a.{cl}" name={q(n)}>' + ('' if v == 'ok' else '<skipped/>' if v == 'SKIP' else f'<failure message={q(v)}>x</failure>') + '</testcase>' for n, v in l)
            f = sum(v not in ('ok', 'SKIP') for _, v in l)
            open(f'{self.d}/{cl}.xml', 'w').write(f'<testsuite name="a.{cl}" tests="{len(l)}" failures="{f}" errors="0">{corps}</testsuite>')
        return self.juge()

    def juge(self): return C.juger(*C.lire(self.d), PREVUS, LISTE)

    def test_seul_le_defaut_connu(self):
        non, l = self.passage(); self.assertEqual([], non); self.assertIn('### ⚠ Défauts connus et acceptés : 1', l); self.assertIn('### ❌ NOUVEAUX échecs : 0', l)
    def test_nouvel_echec(self):
        non, l = self.passage(Vf_vfq='la VFQ est refusée'); self.assertEqual(['1 nouvel échec'], non); self.assertTrue(any('la VFQ est refusée' in x for x in l))
    def test_defaut_connu_d_une_autre_forme(self): self.assertEqual(['1 nouvel échec'], self.passage(Alloc_fuite='expected:<0> but was:<999>')[0])
    def test_defaut_repare_qui_revient(self):
        non, l = self.passage(Doc_vide='expected null'); self.assertEqual(['un défaut déjà réparé est revenu'], non); self.assertIn('### ❌ NOUVEAUX échecs : 0', l)
    def test_test_supprime(self): self.assertEqual(['1 test(s) attendu(s) absent(s)'], self.passage(retire=['Vf.vfq'])[0])
    def test_test_desactive(self): self.assertEqual(['1 test(s) désactivé(s)'], self.passage(Vf_vfq='SKIP')[0])
    def test_defaut_connu_desactive(self): self.assertTrue(self.passage(Alloc_fuite='SKIP')[0])
    def test_defaut_connu_gueri(self): self.assertEqual(1, len(self.passage(Alloc_fuite='ok')[0]))
    def test_test_ajoute_bon(self): self.assertEqual([], self.passage(Neuf_bon='ok')[0])
    def test_test_ajoute_mauvais(self): self.assertEqual(['1 nouvel échec'], self.passage(Neuf_bon='raté')[0])
    def test_test_ajoute_desactive(self): self.assertTrue(self.passage(Neuf_bon='SKIP')[0])
    def test_aucun_resultat(self): self.assertTrue(any('n’ont pas tourné' in x for x in self.juge()[0]))
    def test_resultat_coupe(self):
        self.passage(); open(f'{self.d}/Vf.xml', 'w').write('<testsuite name="a.Vf" tests="2"><testcase'); self.assertTrue(any('illisible' in x for x in self.juge()[0]))
    def test_resultat_incomplet(self):
        self.passage(); open(f'{self.d}/Z.xml', 'w').write('<testsuite name="a.Z" tests="3" failures="0" errors="0"/>'); self.assertTrue(any('incomplet' in x for x in self.juge()[0]))
    def test_liste_vide(self):
        self.passage(); self.assertTrue(any('vide' in x for x in C.juger(*C.lire(self.d), [], LISTE)[0]))
    def test_relance(self):
        e = lambda c: [{'name': C.ETAPE, 'conclusion': c}]
        self.assertEqual([1], C.relance_refusee([(1, e('failure')), (2, e('success'))])); self.assertEqual([], C.relance_refusee([(1, e('skipped')), (2, [])]))
    def test_sortie(self):
        with contextlib.redirect_stdout(io.StringIO()): self.assertEqual((0, 1), (C.verdict([], []), C.verdict(['non'], [])))
    def test_vraie_liste(self):
        import json
        with open(os.path.join(C.ICI, 'defauts-connus.json'), encoding='utf-8') as f: l = json.load(f)
        t = {x for x, _ in C.attendus()}
        self.assertGreater(len(t), 1800); self.assertEqual(['androidx.media3.exoplayer.upstream.DefaultAllocatorTest | testLateReleasedAllocationsMemoryLeak'], [d['test'] for d in l['connus']])
        for d in l['connus'] + l['repares']: self.assertIn(d['test'], t)


class Numero(unittest.TestCase):
    """Faux dépôt complet : une « stable » distante, des versions publiées, des retours arrière."""
    def setUp(self):
        self.d = tempfile.mkdtemp(); self.la = os.getcwd(); self.avant = (C.ICI, C.retours)
        g = self.g = lambda *a: self.assertEqual(0, C.git(*a)[0], a)
        os.makedirs(self.d + '/r'); os.chdir(self.d + '/r'); g('init', '-q', '-b', C.STABLE); g('config', 'user.name', 'x'); g('config', 'user.email', 'x@x')
        C.ICI = self.d + '/r/securite'; self.v185 = self.pose('a', '185'); g('tag', 'v2.0.185'); self.v186 = self.pose('a', '186'); g('tag', 'v2.0.186')
        g('init', '-q', '--bare', self.d + '/o.git'); g('remote', 'add', 'origin', self.d + '/o.git'); g('push', '-q', 'origin', C.STABLE)
        v = {n: {'commit': c, 'tests': C.git('rev-parse', c + ':app/src/test')[1]} for n, c in (('2.0.185', self.v185), ('2.0.186', self.v186))}
        C.retours = lambda: v
    def tearDown(self): os.chdir(self.la); C.ICI, C.retours = self.avant; shutil.rmtree(self.d)
    def pose(self, f, t, chemin='app/src/main/'):
        for x, y in [(chemin + f, t)] + ([('app/src/test/t', 'tests ' + t)] if f == 'a' else []):
            os.makedirs(os.path.dirname(x), exist_ok=True)
            with open(x, 'w') as o: o.write(y)
        self.g('add', '-A'); self.g('commit', '-q', '-m', t); return C.git('rev-parse', 'HEAD')[1]
    def envoie(self, *a): self.g('push', '-q', *a, 'origin', 'HEAD:' + C.STABLE)
    def dit(self):
        s = io.StringIO()
        with contextlib.redirect_stdout(s): r = C.numero()
        return r, s.getvalue()

    def test_suite_sans_trou(self):
        self.assertEqual(([], 187), C.numero_suivant(['v2.0.9', 'v2.0.186', 'v1.0.169', 'v2.0.185'])); self.assertEqual(1417, C.ECART + 186)
    def test_versions_introuvables(self): self.assertIsNone(C.numero_suivant([])[1]); self.assertTrue(C.numero_suivant(['v2.0.99'])[0])
    def test_nouveau_code(self):
        self.pose('b', 'neuf'); self.envoie(); r, t = self.dit(); self.assertEqual(0, r, t); self.assertIn('2.0.187 (code 1418)', t)
    def test_deja_publie(self): r, t = self.dit(); self.assertEqual(1, r); self.assertIn('déjà publié', t)
    def test_envoi_force_d_un_ancien_code(self):
        self.g('reset', '-q', '--hard', self.v185); self.envoie('-f'); r, t = self.dit(); self.assertEqual(1, r); self.assertIn('envoi forcé', t)
    def test_ancien_passage_relance(self):
        self.pose('b', 'un'); un = C.git('rev-parse', 'HEAD')[1]; self.pose('b', 'deux'); self.envoie(); self.g('checkout', '-q', un); r, t = self.dit(); self.assertEqual(1, r); self.assertIn('bout de la stable', t)
    def test_autre_branche(self): self.pose('b', 'neuf'); self.assertEqual(1, self.dit()[0])
    def test_ancien_fichier_revenu(self):
        self.pose('release-666tv.yml', 'x', '.github/workflows/'); self.envoie(); r, t = self.dit(); self.assertEqual(1, r); self.assertIn('est revenu', t)

    def test_retour_reconnu_seulement_si_identique(self):
        self.assertEqual('2.0.186', C.version_de_retour('HEAD'))
        self.pose('x', 'contrôle', 'securite/'); self.assertEqual('2.0.186', C.version_de_retour('HEAD'))
        self.pose('b', 'une ligne'); self.assertIsNone(C.version_de_retour('HEAD'))
    def test_plancher(self):
        """185 elle-même passe, même si un commit d'avant avait déjà son code ; 184 reste interdite."""
        avant = C.PLANCHER; self.addCleanup(setattr, C, 'PLANCHER', avant)
        def dit():
            with contextlib.redirect_stdout(io.StringIO()): return C.retour()
        self.pose('b', 'code 184'); self.pose('b', 'code 185'); self.pose('note', 'x', 'securite/'); C.PLANCHER = C.git('rev-parse', 'HEAD')[1]; self.pose('b', 'code 186')
        self.assertEqual(0, dit()); self.pose('b', 'code 185'); self.assertEqual(0, dit()); self.pose('b', 'code 184'); self.assertEqual(1, dit())
    def test_retour_avec_un_test_change(self):
        self.pose('t', 'test affaibli', 'app/src/test/'); self.assertIsNone(C.version_de_retour('HEAD'))


class Retours(unittest.TestCase):
    def test_listes_de_retour(self):
        """Seulement 2.0.185 et au-dessus ; chaque ancien échec est nommé, et jamais un test de moins sans le dire."""
        import json
        self.assertEqual({'2.0.185', '2.0.186'}, set(C.retours()))
        for v in C.retours():
            d = os.path.join(C.ICI, 'retours', v)
            with open(d + '/defauts-connus.json', encoding='utf-8') as f: l = json.load(f)
            t = {x for x, _ in C.attendus(d)}; self.assertGreater(len(t), 1800); self.assertEqual(2, len(l['connus']))
            for x in l['connus']: self.assertIn(x['test'], t); self.assertTrue(x['message'] and x['accepte'])


class Paquet(unittest.TestCase):
    def juge(self, sur='arm64-v8a', **k):
        import paquet as Q
        o = lambda a: dict(signe=True, cles=['c1'], paquet=Q.P, version='2.0.186', code=1417, abi=[a], essai=False, piliers=list(Q.PILIERS), droits=['x'])
        n = {a: dict(o(a), version='2.0.187', code=1418) for a in Q.ABIS}; n[sur].update(k)
        return Q.juger('2.0.187', 1418, n, {a: o(a) for a in Q.ABIS})
    def test_bon_paquet(self): self.assertEqual([], self.juge()[0])
    def test_mauvais_paquets(self):
        import paquet as Q
        for k in (dict(signe=False), dict(cles=['autre']), dict(cles=['c1', 'c2']), dict(paquet='com.nuvio.app'), dict(version='2.0.186'), dict(code=1417), dict(code=1419), dict(abi=['x86']), dict(essai=True), dict(piliers=[p for p in Q.PILIERS if 'HOME' not in p])):
            for a in Q.ABIS: self.assertTrue(self.juge(a, **k)[0], k)
    def test_numero_pas_au_dessus(self):
        import paquet as Q
        f = lambda c: {a: dict(signe=True, cles=['c'], paquet=Q.P, version='v', code=c, abi=[a], essai=False, piliers=list(Q.PILIERS), droits=[]) for a in Q.ABIS}
        self.assertTrue(Q.juger('v', 5, f(5), f(5))[0]); self.assertTrue(Q.juger('v', 5, f(5), f(6))[0]); self.assertEqual([], Q.juger('v', 5, f(5), f(4))[0])
    def test_fichier_absent(self):
        import paquet as Q
        self.assertEqual(2, len(Q.juger('v', 5, {}, {})[0]))
    def test_autorisation_nouvelle_signalee(self): self.assertTrue(any('nouvelles autorisations' in x and 'camera' in x for x in self.juge(droits=['x', 'camera'])[1]))


if __name__ == '__main__': unittest.main()
