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


if __name__ == '__main__': unittest.main()
