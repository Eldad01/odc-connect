import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'offres' },

  {
    path: 'connexion',
    title: 'Connexion · ODC Connect',
    loadComponent: () => import('./pages/auth/connexion/connexion').then((m) => m.Connexion),
  },
  {
    path: 'activation',
    title: 'Activer mon compte · ODC Connect',
    loadComponent: () => import('./pages/auth/activation/activation').then((m) => m.Activation),
  },

  {
    path: '',
    loadComponent: () =>
      import('./mises-en-page/mise-en-page-participant/mise-en-page-participant').then((m) => m.MiseEnPageParticipant),
    children: [
      { path: 'offres', title: 'Offres · ODC Connect', loadComponent: () => import('./pages/participant/offres/offres').then((m) => m.Offres) },
      { path: 'offres/:id', title: 'Détail de l’offre · ODC Connect', loadComponent: () => import('./pages/participant/detail-offre/detail-offre').then((m) => m.DetailOffre) },
      { path: 'favoris', title: 'Mes favoris · ODC Connect', loadComponent: () => import('./pages/participant/favoris/favoris').then((m) => m.Favoris) },
      { path: 'candidatures', title: 'Mes candidatures · ODC Connect', loadComponent: () => import('./pages/participant/candidatures/candidatures').then((m) => m.Candidatures) },
      { path: 'notifications', title: 'Notifications · ODC Connect', loadComponent: () => import('./pages/participant/notifications/notifications').then((m) => m.Notifications) },
      { path: 'profil', title: 'Mon profil · ODC Connect', loadComponent: () => import('./pages/participant/profil/profil').then((m) => m.Profil) },
      { path: 'profil/declarer', title: 'Déclarer une formation · ODC Connect', loadComponent: () => import('./pages/participant/declarer-formation/declarer-formation').then((m) => m.DeclarerFormation) },
    ],
  },

  {
    path: 'admin',
    loadComponent: () =>
      import('./mises-en-page/mise-en-page-admin/mise-en-page-admin').then((m) => m.MiseEnPageAdmin),
    children: [
      { path: '', title: 'Tableau de bord · ODC Connect', loadComponent: () => import('./pages/admin/tableau-de-bord/tableau-de-bord').then((m) => m.TableauDeBord) },
      { path: 'participants', title: 'Participants · ODC Connect', loadComponent: () => import('./pages/admin/participants/participants').then((m) => m.Participants) },
      { path: 'participants/inscrire', title: 'Inscrire des participants · ODC Connect', loadComponent: () => import('./pages/admin/inscription/inscription').then((m) => m.Inscription) },
      { path: 'verifications', title: 'Périodes à vérifier · ODC Connect', loadComponent: () => import('./pages/admin/verifications/verifications').then((m) => m.Verifications) },
      { path: 'offres', title: 'Offres · Administration', loadComponent: () => import('./pages/admin/offres-admin/offres-admin').then((m) => m.OffresAdmin) },
      { path: 'offres/publier', title: 'Publier une offre · ODC Connect', loadComponent: () => import('./pages/admin/publier-offre/publier-offre').then((m) => m.PublierOffre) },
      { path: 'formations', title: 'Formations · ODC Connect', loadComponent: () => import('./pages/admin/formations/formations').then((m) => m.Formations) },
    ],
  },

  { path: '**', redirectTo: 'offres' },
];