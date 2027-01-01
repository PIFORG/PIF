import {
  passwordStrength,
  validateChangePassword,
  validateEmailChange,
  validateEmailOnly,
  validateLogin,
  validateMfaCode,
  validateMfaEnableCode,
  validateMfaSetup,
  validateNewPassword,
  validateProfile,
  validateRegister,
  validateResetPassword,
  type ProfileValues,
} from './validators';

describe('form validation', () => {
  it('validates the sign-in form', () => {
    expect(validateLogin({ email: '', password: '' }).errors).toEqual({
      email: 'Saisissez une adresse e-mail valide',
      password: 'Le mot de passe est obligatoire',
    });
    expect(validateLogin({ email: '  ada@example.com ', password: 'x' })).toEqual({
      values: { email: 'ada@example.com', password: 'x' },
      errors: {},
    });
  });

  it.each([
    ['a@b.co', true],
    ['a@b', false],
    ['a.b@c.d', false],
    ['user+x@ex-ample.com', true],
    ['é@x.com', false],
    ['a@b.c', false],
    ['.a@b.co', false],
    ['a..b@c.co', false],
  ])('accepts %s as an email: %s', (email, valid) => {
    expect(!validateLogin({ email, password: 'x' }).errors.email).toBe(valid);
  });

  it('validates the MFA code', () => {
    expect(validateMfaCode(' 12345 ').error).toBe('Saisissez un code à 6 chiffres ou un code de récupération');
    expect(validateMfaCode('x'.repeat(40)).error).toBe('Au plus 32 caractères');
    expect(validateMfaCode(' 123456 ')).toEqual({ code: '123456' });
  });

  const valid: ProfileValues = {
    firstName: 'Ada',
    lastName: 'Lovelace',
    experienceLevel: 'BEGINNER',
    preferredCurrency: 'eur',
    timezone: 'Africa/Tunis',
    chartTheme: 'trading_desk',
    trainingDifficulty: 'adaptive',
    notifyEmailSecurity: true,
    notifyMarketDigest: false,
    reduceMotion: false,
    highContrast: false,
  };

  it('validates the profile form', () => {
    expect(validateProfile(valid).errors).toEqual({});
    expect(validateProfile({ ...valid, firstName: '   ', lastName: 'y'.repeat(81), preferredCurrency: 'x' }).errors).toEqual({
      firstName: 'Ce champ est obligatoire',
      lastName: 'Au plus 80 caractères',
      preferredCurrency: 'Choisissez un code devise à 3 lettres',
    });
    expect(validateProfile({ ...valid, experienceLevel: 'Z' }).errors.experienceLevel).toBe(
      "Valeur d'énumération invalide. Attendu 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED', reçu 'Z'",
    );
  });

  it.each([
    ['', 'Le mot de passe doit contenir au moins 8 caractères'],
    ['😀😀😀😀😀😀😀', 'Le mot de passe doit contenir au moins 8 caractères'],
    ['a1!'.repeat(43), 'Le mot de passe est trop long'],
    ['12345678!', 'Le mot de passe doit contenir une lettre'],
    ['abcdefgh!', 'Le mot de passe doit contenir un chiffre'],
    ['abcdefg 1', 'Le mot de passe doit contenir un symbole'],
    ['Ünïcode1€', undefined],
  ])('applies passwordRules to %j', (password, message) => {
    expect(validateNewPassword(password)).toBe(message);
  });

  it('validates the registration form, including the confirmation refinement', () => {
    expect(validateRegister({ firstName: ' ', lastName: '', email: 'x', password: '', confirmPassword: 'y', referralCode: '' }).errors).toEqual({
      firstName: 'Le prénom est obligatoire',
      lastName: 'Le nom est obligatoire',
      email: 'Saisissez une adresse e-mail valide',
      password: 'Le mot de passe doit contenir au moins 8 caractères',
      confirmPassword: 'Les mots de passe ne correspondent pas',
    });
    expect(
      validateRegister({
        firstName: ' Ada ',
        lastName: 'L'.repeat(81),
        email: ` ${'a'.repeat(250)}@b.co `,
        password: 'Engine#1843',
        confirmPassword: 'Engine#1843',
        referralCode: ' ab3d-ef7h ',
      }),
    ).toEqual({
      values: {
        firstName: 'Ada',
        lastName: 'L'.repeat(81),
        email: `${'a'.repeat(250)}@b.co`,
        password: 'Engine#1843',
        confirmPassword: 'Engine#1843',
        referralCode: 'AB3DEF7H',
      },
      errors: {
        lastName: 'Au plus 80 caractères',
        email: 'Au plus 254 caractères',
      },
    });
    expect(
      validateRegister({ firstName: 'A', lastName: 'B', email: 'a@b.co', password: 'Engine#1843',
        confirmPassword: 'Engine#1843', referralCode: 'BONJOUR1' }).errors,
    ).toEqual({ referralCode: 'Le code de parrainage compte 8 lettres ou chiffres' });
  });

  it('validates the e-mail-only, reset and change-password forms', () => {
    expect(validateEmailOnly({ email: ' ada@example.com ' })).toEqual({ values: { email: 'ada@example.com' }, errors: {} });
    expect(validateEmailOnly({ email: 'ada' }).errors).toEqual({ email: 'Saisissez une adresse e-mail valide' });
    expect(validateResetPassword({ password: 'Engine#1843', confirmPassword: 'Engine#1844' }).errors).toEqual({
      confirmPassword: 'Les mots de passe ne correspondent pas',
    });
    expect(
      validateChangePassword({ currentPassword: '', newPassword: 'short', confirmPassword: 'short', totpCode: '' }).errors,
    ).toEqual({
      currentPassword: 'Le mot de passe actuel est obligatoire',
      newPassword: 'Le mot de passe doit contenir au moins 8 caractères',
    });
  });

  it('validates the email-change and MFA forms', () => {
    expect(validateEmailChange({ newEmail: ' new@example.com ', password: '', totpCode: '' })).toEqual({
      values: { newEmail: 'new@example.com', password: '', totpCode: '' },
      errors: { password: 'Le mot de passe est obligatoire' },
    });
    expect(validateMfaSetup({ password: '' }).errors).toEqual({ password: 'Le mot de passe est obligatoire' });
    expect(validateMfaEnableCode({ code: '12a456' }).errors).toEqual({ code: "Saisissez le code à 6 chiffres de l'authentificateur" });
    expect(validateMfaEnableCode({ code: ' 123456 ' })).toEqual({ values: { code: '123456' }, errors: {} });
  });

  it('rates password strength', () => {
    expect(passwordStrength('')).toEqual({ score: 0, label: 'Très faible' });
    expect(passwordStrength('abcdefgh')).toEqual({ score: 2, label: 'Moyen' });
    expect(passwordStrength('Correct horse 9')).toEqual({ score: 5, label: 'Excellent' });
  });
});
